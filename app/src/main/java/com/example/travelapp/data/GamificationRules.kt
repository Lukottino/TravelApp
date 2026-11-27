package com.example.travelapp.data

import com.example.travelapp.data.model.Badge

// regole della gamification: punti per azione, livelli e catalogo badge
object GamificationRules {

    // punti assegnati per ogni azione
    const val POINTS_CREATE_TRIP = 10
    const val POINTS_ADD_PHOTO = 5
    const val POINTS_ADD_FAVORITE = 5
    const val POINTS_ADD_FRIEND = 20

    // ogni 100 punti si sale di livello
    const val POINTS_PER_LEVEL = 100
    fun levelForPoints(points: Int): Int = points / POINTS_PER_LEVEL + 1

    // punti bonus assegnati allo sblocco di un badge (ricompensa). Scalano con la difficolta'
    fun rewardPoints(badgeId: Int): Int = when (badgeId) {
        BADGE_PRIMO_VIAGGIO, BADGE_PRIMA_FOTO, BADGE_PRIMO_AMICO, BADGE_ESORDIENTE -> 10
        BADGE_CENTURIONE, BADGE_ESPLORATORE, BADGE_FOTOGRAFO, BADGE_SOCIEVOLE, BADGE_GIRAMONDO -> 25
        BADGE_VETERANO, BADGE_GRAN_VIAGGIATORE, BADGE_REPORTER, BADGE_STAR -> 50
        BADGE_LEGGENDA -> 100
        else -> 0
    }

    // id stabili dei badge: inseriti espliciti nel seeding cosi' possiamo riferirli da codice
    const val BADGE_PRIMO_VIAGGIO = 1
    const val BADGE_ESPLORATORE = 2
    const val BADGE_FOTOGRAFO = 3
    const val BADGE_SOCIEVOLE = 4
    const val BADGE_VETERANO = 5
    const val BADGE_GIRAMONDO = 6
    const val BADGE_GRAN_VIAGGIATORE = 7
    const val BADGE_REPORTER = 8
    const val BADGE_STAR = 9
    const val BADGE_LEGGENDA = 10
    const val BADGE_PRIMA_FOTO = 11
    const val BADGE_PRIMO_AMICO = 12
    const val BADGE_ESORDIENTE = 13
    const val BADGE_CENTURIONE = 14

    // soglie di sblocco
    const val THRESHOLD_ESPLORATORE_TRIPS = 5
    const val THRESHOLD_FOTOGRAFO_PHOTOS = 5
    const val THRESHOLD_SOCIEVOLE_FRIENDS = 3
    const val THRESHOLD_VETERANO_POINTS = 200
    const val THRESHOLD_GIRAMONDO_DESTINATIONS = 3
    const val THRESHOLD_GRAN_VIAGGIATORE_TRIPS = 15
    const val THRESHOLD_REPORTER_PHOTOS = 20
    const val THRESHOLD_STAR_FRIENDS = 10
    const val THRESHOLD_LEGGENDA_POINTS = 500
    const val THRESHOLD_ESORDIENTE_POINTS = 50
    const val THRESHOLD_CENTURIONE_POINTS = 100

    // progresso verso un badge: (attuale, obiettivo). Null se il badge non ha una soglia numerica
    fun progressFor(
        badgeId: Int,
        trips: Int,
        photos: Int,
        friends: Int,
        points: Int,
        destinations: Int
    ): Pair<Int, Int>? =
        when (badgeId) {
            BADGE_PRIMO_VIAGGIO -> trips to 1
            BADGE_ESPLORATORE -> trips to THRESHOLD_ESPLORATORE_TRIPS
            BADGE_FOTOGRAFO -> photos to THRESHOLD_FOTOGRAFO_PHOTOS
            BADGE_SOCIEVOLE -> friends to THRESHOLD_SOCIEVOLE_FRIENDS
            BADGE_VETERANO -> points to THRESHOLD_VETERANO_POINTS
            BADGE_GIRAMONDO -> destinations to THRESHOLD_GIRAMONDO_DESTINATIONS
            BADGE_GRAN_VIAGGIATORE -> trips to THRESHOLD_GRAN_VIAGGIATORE_TRIPS
            BADGE_REPORTER -> photos to THRESHOLD_REPORTER_PHOTOS
            BADGE_STAR -> friends to THRESHOLD_STAR_FRIENDS
            BADGE_LEGGENDA -> points to THRESHOLD_LEGGENDA_POINTS
            BADGE_PRIMA_FOTO -> photos to 1
            BADGE_PRIMO_AMICO -> friends to 1
            BADGE_ESORDIENTE -> points to THRESHOLD_ESORDIENTE_POINTS
            BADGE_CENTURIONE -> points to THRESHOLD_CENTURIONE_POINTS
            else -> null
        }

    // catalogo da seminare nel DB (iconName = emoji mostrata nella UI).
    // description scritta come OBIETTIVO: si legge bene sia da badge bloccato che sbloccato
    val catalog = listOf(
        Badge(BADGE_PRIMO_VIAGGIO, "Primo viaggio", "Crea il tuo primo viaggio", "🧳"),
        Badge(BADGE_ESPLORATORE, "Esploratore", "Crea in totale 5 viaggi", "🗺️"),
        Badge(BADGE_FOTOGRAFO, "Fotografo", "Aggiungi 5 foto ai tuoi viaggi", "📸"),
        Badge(BADGE_SOCIEVOLE, "Socievole", "Stringi 3 amicizie", "👥"),
        Badge(BADGE_VETERANO, "Veterano", "Raggiungi 200 punti totali", "🏆"),
        Badge(BADGE_GIRAMONDO, "Giramondo", "Visita 3 destinazioni diverse", "🌍"),
        Badge(BADGE_GRAN_VIAGGIATORE, "Gran Viaggiatore", "Crea in totale 15 viaggi", "✈️"),
        Badge(BADGE_REPORTER, "Reporter", "Aggiungi 20 foto ai tuoi viaggi", "📷"),
        Badge(BADGE_STAR, "Star", "Stringi 10 amicizie", "🌟"),
        Badge(BADGE_LEGGENDA, "Leggenda", "Raggiungi 500 punti totali", "👑"),
        Badge(BADGE_PRIMA_FOTO, "Prima foto", "Aggiungi la tua prima foto", "🖼️"),
        Badge(BADGE_PRIMO_AMICO, "Primo amico", "Stringi la tua prima amicizia", "🤝"),
        Badge(BADGE_ESORDIENTE, "Esordiente", "Raggiungi 50 punti", "🌱"),
        Badge(BADGE_CENTURIONE, "Centurione", "Raggiungi 100 punti", "💯")
    )
}
