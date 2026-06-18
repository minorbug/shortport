package com.shortport.radio.ui

/**
 * Best-effort continent from a KiwiSDR's free-text location ("Russikon Switzerland",
 * "San Jose, California, USA", "Aichi, JP"). Heuristic keyword + ISO-code match; anything
 * unrecognized falls into "Other". Order matters where names overlap.
 */
fun continentOf(location: String): String {
    val s = location.lowercase()
    val tokens = Regex("[a-z]+").findAll(s).map { it.value }.toSet()   // whole words incl. 2-letter codes
    fun has(names: List<String>, codes: Set<String>) = names.any { s.contains(it) } || codes.any { it in tokens }
    return when {
        has(OCEANIA, OCEANIA_CC) -> "Oceania"
        has(SOUTH_AMERICA, SA_CC) -> "South America"
        has(AFRICA, AF_CC) -> "Africa"
        has(ASIA, ASIA_CC) -> "Asia"
        has(NORTH_AMERICA, NA_CC) -> "North America"
        has(EUROPE, EUROPE_CC) -> "Europe"
        else -> "Other"
    }
}

private val OCEANIA = listOf("australia", "new zealand", "tasmania", "queensland", "victoria au")
private val OCEANIA_CC = setOf("au", "nz", "aus")

private val SOUTH_AMERICA = listOf("brazil", "brasil", "argentina", "chile", "peru", "colombia",
    "venezuela", "uruguay", "ecuador", "bolivia", "paraguay")
private val SA_CC = setOf("br", "ar", "cl", "pe", "co", "ve", "uy", "ec", "bo", "py")

private val AFRICA = listOf("south africa", "egypt", "kenya", "nigeria", "morocco", "namibia",
    "tunisia", "algeria", "ghana", "tanzania", "zimbabwe", "mauritius", "reunion", "senegal")
private val AF_CC = setOf("za", "eg", "ke", "ng", "ma", "na", "tn", "dz", "gh")

private val ASIA = listOf("japan", "china", "india", "korea", "thailand", "vietnam", "indonesia",
    "malaysia", "singapore", "philippines", "taiwan", "israel", "turkey", "kazakhstan", "hong kong",
    "emirates", "qatar", "saudi", "iran", "iraq", "pakistan", "bangladesh", "sri lanka", "nepal",
    "mongolia", "jordan", "lebanon", "armenia", "azerbaijan")
private val ASIA_CC = setOf("jp", "cn", "in", "kr", "th", "vn", "id", "my", "sg", "ph", "tw",
    "il", "tr", "kz", "hk", "ae", "qa", "sa", "ir", "pk", "bd", "lk", "np")

private val NORTH_AMERICA = listOf("usa", "u.s.a", "united states", "u.s.", "canada", "mexico",
    "california", "texas", "florida", "new york", "washington", "oregon", "arizona", "colorado",
    "nevada", "illinois", "ohio", "michigan", "virginia", "carolina", "massachusetts",
    "pennsylvania", "hawaii", "alaska", "utah", "idaho", "montana", "kansas", "missouri",
    "tennessee", "kentucky", "indiana", "wisconsin", "minnesota", "iowa", "oklahoma", "arkansas",
    "alabama", "mississippi", "louisiana", "maryland", "connecticut", "vermont", "ontario",
    "quebec", "alberta", "british columbia", "manitoba")
private val NA_CC = setOf("us", "usa", "ca", "mx")

private val EUROPE = listOf("germany", "deutsch", "france", "french", "united kingdom", "england",
    "scotland", "wales", "britain", "ireland", "netherlands", "holland", "belgium", "switzerland",
    "schweiz", "suisse", "austria", "italy", "italia", "spain", "espan", "portugal", "poland",
    "polska", "sweden", "sverige", "norway", "norge", "finland", "denmark", "danmark", "czech",
    "slovak", "sloven", "hungary", "romania", "greece", "ukrain", "serbia", "croatia", "bulgaria",
    "eston", "latvia", "lithuania", "iceland", "luxembourg", "malta", "cyprus", "moldova",
    "belarus", "bosnia", "albania", "macedonia", "russia")
private val EUROPE_CC = setOf("de", "fr", "gb", "uk", "nl", "ch", "it", "es", "pt", "pl", "se",
    "no", "fi", "dk", "cz", "sk", "si", "hu", "ro", "gr", "ua", "rs", "hr", "bg", "ee", "lv",
    "lt", "is", "lu", "at", "be", "ie", "ru")
