package com.example.travelapp.viewmodel

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.map
import androidx.lifecycle.viewModelScope
import com.example.travelapp.data.database.AppDatabase
import com.example.travelapp.data.GamificationRules
import com.example.travelapp.data.model.*
import com.example.travelapp.data.repository.AppRepository
import androidx.work.*
import androidx.work.WorkManager
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class AppViewModel(context: Context) : ViewModel() {
    private val workManager = WorkManager.getInstance(context.applicationContext)
    private val database = AppDatabase.getDatabase(context)
    private val repository = AppRepository(
        database.tripDao(),
        database.userDao(),
        database.locationDao(),
        database.favoritePlaceDao(),
        database.settingsDao(),
        database.friendshipDao(),
        database.friendRequestDao(),
        database.tripParticipantDao(),
        database.tripPhotoDao(),
        database.userStatsDao(),
        database.badgeDao(),
        database.userBadgeDao()
    )

    init {
        // semina il catalogo badge una volta (insert idempotente: se gia' presenti non fa nulla)
        viewModelScope.launch {
            GamificationRules.catalog.forEach { repository.insertBadge(it) }
        }
    }

    val allTrips: LiveData<List<Trip>> = repository.allTrips
    val allLocations: LiveData<List<LocationLog>> = repository.allLocations
    val allFavorites: LiveData<List<FavoritePlace>> = repository.allFavorites
    val settings: LiveData<Settings?> = repository.settings

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser

    // --- Friends ---
    val friends: StateFlow<List<User>> = currentUser
        .flatMapLatest { user ->
            if (user != null) repository.getFriends(user.id) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val incomingRequests: StateFlow<List<FriendRequest>> = currentUser
        .flatMapLatest { user ->
            if (user != null) repository.getIncomingRequests(user.id) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sentRequests: StateFlow<List<FriendRequest>> = currentUser
        .flatMapLatest { user ->
            if (user != null) repository.getSentRequests(user.id) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- Gamification (per la UI) ---
    val currentStats: StateFlow<UserStats?> = currentUser
        .flatMapLatest { user ->
            if (user != null) repository.getStats(user.id) else flowOf(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val earnedBadges: StateFlow<List<Badge>> = currentUser
        .flatMapLatest { user ->
            if (user != null) repository.getBadgesForUser(user.id) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allBadges: StateFlow<List<Badge>> = repository.allBadges
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val leaderboard: StateFlow<List<LeaderboardEntry>> = currentUser
        .flatMapLatest { user ->
            if (user != null) repository.getLeaderboard(user.id) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // conteggio foto dell'utente corrente: alimenta il progresso del badge "Fotografo"/"Reporter"
    val photoCount: StateFlow<Int> = currentUser
        .flatMapLatest { user ->
            if (user != null) repository.countPhotosByUserFlow(user.id) else flowOf(0)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // destinazioni diverse: alimenta il progresso del badge "Giramondo"
    val destinationCount: StateFlow<Int> = currentUser
        .flatMapLatest { user ->
            if (user != null) repository.countDistinctDestinationsFlow(user.id) else flowOf(0)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // evento one-shot: emesso quando un badge viene sbloccato per la prima volta -> la UI mostra il popup
    private val _badgeUnlocked = MutableSharedFlow<Badge>(extraBufferCapacity = 4)
    val badgeUnlocked: SharedFlow<Badge> = _badgeUnlocked

    // assicura che l'utente abbia una riga di stats (chiamata al login/registrazione)
    private suspend fun ensureStats(userId: Int) {
        repository.insertStats(UserStats(userId = userId))
    }

    // somma punti dopo un'azione, ricalcola il livello e controlla i badge.
    // suspend: va chiamata DENTRO la coroutine dell'azione, dopo che la scrittura sul DB e' finita,
    // cosi' i conteggi (foto, amici) sono gia' aggiornati
    private suspend fun applyReward(points: Int, tripDelta: Int = 0) {
        val userId = _currentUser.value?.id ?: return
        ensureStats(userId)
        val stats = repository.getStatsOnce(userId) ?: UserStats(userId = userId)
        val newPoints = stats.points + points
        val updated = stats.copy(
            points = newPoints,
            totalTrips = stats.totalTrips + tripDelta,
            level = GamificationRules.levelForPoints(newPoints)
        )
        repository.updateStats(updated)
        settleBadges(userId, notify = true)
    }

    // sblocca i badge finche' ce ne sono di nuovi: i bonus in punti di un badge possono far superare
    // la soglia di un altro, quindi si itera fino a stabilizzazione (al massimo = numero di badge)
    private suspend fun settleBadges(userId: Int, notify: Boolean) {
        do {
            val stats = repository.getStatsOnce(userId) ?: return
            val unlockedSomething = checkBadges(userId, stats, notify)
        } while (unlockedSomething)
    }

    // controlla tutte le soglie e sblocca i badge raggiunti (insert idempotente: non ri-sblocca).
    // ritorna true se ha sbloccato almeno un badge nuovo in questa passata.
    // notify=false durante il ricalcolo retroattivo, per non mostrare una raffica di popup al login
    private suspend fun checkBadges(userId: Int, stats: UserStats, notify: Boolean = true): Boolean {
        val photos = repository.countPhotosByUser(userId)
        val friends = repository.countFriends(userId)
        val destinations = repository.countDistinctDestinations(userId)
        var any = false
        // viaggi
        if (stats.totalTrips >= 1)
            any = unlockBadge(userId, GamificationRules.BADGE_PRIMO_VIAGGIO, notify) || any
        if (stats.totalTrips >= GamificationRules.THRESHOLD_ESPLORATORE_TRIPS)
            any = unlockBadge(userId, GamificationRules.BADGE_ESPLORATORE, notify) || any
        if (stats.totalTrips >= GamificationRules.THRESHOLD_GRAN_VIAGGIATORE_TRIPS)
            any = unlockBadge(userId, GamificationRules.BADGE_GRAN_VIAGGIATORE, notify) || any
        // foto
        if (photos >= 1)
            any = unlockBadge(userId, GamificationRules.BADGE_PRIMA_FOTO, notify) || any
        if (photos >= GamificationRules.THRESHOLD_FOTOGRAFO_PHOTOS)
            any = unlockBadge(userId, GamificationRules.BADGE_FOTOGRAFO, notify) || any
        if (photos >= GamificationRules.THRESHOLD_REPORTER_PHOTOS)
            any = unlockBadge(userId, GamificationRules.BADGE_REPORTER, notify) || any
        // amici
        if (friends >= 1)
            any = unlockBadge(userId, GamificationRules.BADGE_PRIMO_AMICO, notify) || any
        if (friends >= GamificationRules.THRESHOLD_SOCIEVOLE_FRIENDS)
            any = unlockBadge(userId, GamificationRules.BADGE_SOCIEVOLE, notify) || any
        if (friends >= GamificationRules.THRESHOLD_STAR_FRIENDS)
            any = unlockBadge(userId, GamificationRules.BADGE_STAR, notify) || any
        // punti
        if (stats.points >= GamificationRules.THRESHOLD_ESORDIENTE_POINTS)
            any = unlockBadge(userId, GamificationRules.BADGE_ESORDIENTE, notify) || any
        if (stats.points >= GamificationRules.THRESHOLD_CENTURIONE_POINTS)
            any = unlockBadge(userId, GamificationRules.BADGE_CENTURIONE, notify) || any
        if (stats.points >= GamificationRules.THRESHOLD_VETERANO_POINTS)
            any = unlockBadge(userId, GamificationRules.BADGE_VETERANO, notify) || any
        if (stats.points >= GamificationRules.THRESHOLD_LEGGENDA_POINTS)
            any = unlockBadge(userId, GamificationRules.BADGE_LEGGENDA, notify) || any
        // destinazioni diverse
        if (destinations >= GamificationRules.THRESHOLD_GIRAMONDO_DESTINATIONS)
            any = unlockBadge(userId, GamificationRules.BADGE_GIRAMONDO, notify) || any
        return any
    }

    // sblocca un singolo badge. Ritorna true SOLO se era nuovo (allora accredita il bonus e notifica)
    private suspend fun unlockBadge(userId: Int, badgeId: Int, notify: Boolean): Boolean {
        val inserted = repository.insertUserBadge(UserBadge(userId = userId, badgeId = badgeId))
        if (inserted == -1L) return false // gia' posseduto
        // ricompensa in punti per lo sblocco
        val bonus = GamificationRules.rewardPoints(badgeId)
        if (bonus > 0) {
            repository.getStatsOnce(userId)?.let { s ->
                val np = s.points + bonus
                repository.updateStats(s.copy(points = np, level = GamificationRules.levelForPoints(np)))
            }
        }
        if (notify) {
            GamificationRules.catalog.find { it.id == badgeId }?.let { _badgeUnlocked.tryEmit(it) }
        }
        return true
    }

    // ricalcolo retroattivo: assegna punti/badge sui dati gia' esistenti (viaggi, foto, amici).
    // non distruttivo: alza i punti al valore base calcolato solo se sono inferiori, cosi' non
    // azzera quanto guadagnato con le azioni (es. i punti dei preferiti, che qui non sono conteggiabili)
    private suspend fun recomputeStats(userId: Int) {
        ensureStats(userId)
        val trips = repository.countTripsByUser(userId)
        val photos = repository.countPhotosByUser(userId)
        val friends = repository.countFriends(userId)
        // bonus dei badge gia' posseduti: cosi' il totale = punti azioni + ricompense badge
        val earnedBonus = repository.getEarnedBadgeIds(userId)
            .sumOf { GamificationRules.rewardPoints(it) }
        val baseline = trips * GamificationRules.POINTS_CREATE_TRIP +
            photos * GamificationRules.POINTS_ADD_PHOTO +
            friends * GamificationRules.POINTS_ADD_FRIEND +
            earnedBonus
        val current = repository.getStatsOnce(userId) ?: UserStats(userId = userId)
        val newPoints = maxOf(current.points, baseline)
        val newTrips = maxOf(current.totalTrips, trips)
        val updated = current.copy(
            points = newPoints,
            totalTrips = newTrips,
            level = GamificationRules.levelForPoints(newPoints)
        )
        repository.updateStats(updated)
        // sblocca in silenzio eventuali badge meritati (che a loro volta accreditano i bonus nuovi)
        settleBadges(userId, notify = false)
    }

    // --- Trips ---
    private fun Trip.withComputedStatus(): Trip {
        if (status == TripStatus.DRAFT) return this
        return copy(status = computeTripStatus(startDate, endDate))
    }

    fun getFeed(): LiveData<List<Trip>> {
        val user = _currentUser.value ?: return MutableLiveData(emptyList())
        return repository.getFeed(user.id).map { trips -> trips.map { it.withComputedStatus() } }
    }

    fun getTripsForCurrentUser(): LiveData<List<Trip>> {
        val user = _currentUser.value ?: return MutableLiveData(emptyList())
        return repository.getTripsForUser(user.id).map { trips -> trips.map { it.withComputedStatus() } }
    }

    fun getTripById(tripId: Int): LiveData<Trip> = repository.getTripById(tripId).map { it.withComputedStatus() }
    fun addTrip(trip: Trip) = viewModelScope.launch {
        val tripId = repository.insertTrip(trip)
        val userId = _currentUser.value?.id ?: return@launch
        repository.insertParticipant(TripParticipant(tripId.toInt(), userId, TripRole.OWNER))
        scheduleReminders(trip.copy(id = tripId.toInt()))
        applyReward(GamificationRules.POINTS_CREATE_TRIP, tripDelta = 1)
    }
    fun updateTrip(trip: Trip) = viewModelScope.launch {
        repository.updateTrip(trip)
        scheduleReminders(trip)
    }
    fun deleteTrip(trip: Trip) = viewModelScope.launch {
        repository.deleteTrip(trip)
        cancelReminders(trip.id)
    }

    // --- Photos ---
    fun getPhotosForTrip(tripId: Int): kotlinx.coroutines.flow.Flow<List<com.example.travelapp.data.model.TripPhoto>> =
        repository.getPhotosForTrip(tripId)

    fun addPhoto(tripId: Int, imageUri: String) {
        val userId = _currentUser.value?.id ?: return
        viewModelScope.launch {
            repository.insertPhoto(com.example.travelapp.data.model.TripPhoto(tripId = tripId, addedBy = userId, imageUri = imageUri))
            applyReward(GamificationRules.POINTS_ADD_PHOTO)
        }
    }

    fun deletePhoto(photo: com.example.travelapp.data.model.TripPhoto) = viewModelScope.launch {
        repository.deletePhoto(photo)
    }

    // --- Participants ---
    fun getParticipants(tripId: Int): kotlinx.coroutines.flow.Flow<List<User>> = repository.getParticipants(tripId)
    fun addParticipant(tripId: Int, userId: Int) = viewModelScope.launch {
        repository.insertParticipant(TripParticipant(tripId, userId, TripRole.MEMBER))
    }
    fun removeParticipant(tripId: Int, userId: Int) = viewModelScope.launch {
        repository.removeParticipant(tripId, userId)
    }

    // --- Misc ---
    fun addLocation(location: LocationLog) = viewModelScope.launch { repository.insertLocation(location) }
    fun addFavorite(favorite: FavoritePlace) = viewModelScope.launch {
        repository.insertFavorite(favorite)
        applyReward(GamificationRules.POINTS_ADD_FAVORITE)
    }
    fun saveSettings(settings: Settings) = viewModelScope.launch { repository.insertSettings(settings) }

    // --- Auth ---
    fun setCurrentUser(user: User) { _currentUser.value = user }
    fun clearCurrentUser() { _currentUser.value = null }

    fun login(email: String, password: String, onSuccess: (User) -> Unit, onError: () -> Unit) {
        viewModelScope.launch {
            val user = repository.getUserByEmail(email)
            if (user != null && user.password == password) {
                _currentUser.value = user
                recomputeStats(user.id)
                onSuccess(user)
            } else {
                onError()
            }
        }
    }

    fun registerUser(user: User, onSuccess: (User) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            val existing = repository.getUserByEmail(user.email)
            if (existing != null) {
                onError("Email già registrata")
            } else {
                val insertedId = repository.insertUser(user)
                val addedUser = user.copy(id = insertedId.toInt())
                _currentUser.value = addedUser
                ensureStats(addedUser.id)
                onSuccess(addedUser)
            }
        }
    }

    fun updateUser(user: User, onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            repository.updateUser(user)
            _currentUser.value = user
            onSuccess()
        }
    }

    // --- Users ---
    suspend fun getUserById(id: Int): User? = repository.getUserById(id)
    suspend fun getTripsForUser(userId: Int): List<Trip> = repository.getTripsForUserList(userId).map { it.withComputedStatus() }

    fun searchUsers(query: String, onResult: (List<User>) -> Unit) {
        val userId = _currentUser.value?.id ?: return
        viewModelScope.launch {
            onResult(repository.searchUsers(query, excludeId = userId))
        }
    }

    // --- Friend requests ---
    fun sendFriendRequest(receiverId: Int) {
        val userId = _currentUser.value?.id ?: return
        viewModelScope.launch { repository.sendFriendRequest(userId, receiverId) }
    }

    fun acceptFriendRequest(request: FriendRequest) {
        viewModelScope.launch {
            repository.acceptFriendRequest(request)
            applyReward(GamificationRules.POINTS_ADD_FRIEND)
        }
    }

    fun removeFriend(friend: User) {
        val userId = _currentUser.value?.id ?: return
        viewModelScope.launch { repository.removeFriend(userId, friend.id) }
    }

    fun rejectFriendRequest(request: FriendRequest) {
        viewModelScope.launch { repository.rejectFriendRequest(request) }
    }

    private fun scheduleReminders(trip: Trip) {
        if (settings.value?.notificationsEnabled == false) return
        cancelReminders(trip.id)

        val now = System.currentTimeMillis()
        val dayMs = 24 * 60 * 60 * 1000L

        val tomorrowDelay = trip.startDate - dayMs - now
        if (tomorrowDelay > 0) {
            enqueueReminder("trip_tomorrow_${trip.id}", trip, isTomorrow = true, delay = tomorrowDelay)
        }

        val todayDelay = trip.startDate - now
        if (todayDelay > 0) {
            enqueueReminder("trip_today_${trip.id}", trip, isTomorrow = false, delay = todayDelay)
        }
    }

    private fun enqueueReminder(uniqueName: String, trip: Trip, isTomorrow: Boolean, delay: Long) {
        val request = OneTimeWorkRequestBuilder<com.example.travelapp.TripReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(
                com.example.travelapp.TripReminderWorker.KEY_TRIP_ID to trip.id,
                com.example.travelapp.TripReminderWorker.KEY_TRIP_NAME to trip.name,
                com.example.travelapp.TripReminderWorker.KEY_DESTINATION to trip.destination,
                com.example.travelapp.TripReminderWorker.KEY_IS_TOMORROW to isTomorrow
            ))
            .build()
        workManager.enqueueUniqueWork(uniqueName, ExistingWorkPolicy.REPLACE, request)
    }

    private fun cancelReminders(tripId: Int) {
        workManager.cancelUniqueWork("trip_tomorrow_$tripId")
        workManager.cancelUniqueWork("trip_today_$tripId")
    }
}
