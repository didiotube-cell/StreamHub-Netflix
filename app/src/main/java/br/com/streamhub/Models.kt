package br.com.streamhub

const val K_LIVE = 0
const val K_MOVIE = 1
const val K_SERIES = 2

class Item(
    val key: String,
    val kind: Int,
    val id: String,
    val title: String,
    val poster: String,
    val group: String,
    val url: String,            // link direto (canal, filme, item de M3U); vazio para série do Xtream
    val plot: String = "",
    val rating: String = "",
    val epgId: String = "",
    val direct: Boolean = true, // false = série do Xtream (precisa buscar temporadas)
    val added: Long = 0L
)

class Episode(
    val key: String, val title: String, val url: String,
    val season: Int, val num: Int, val poster: String, val plot: String, val duration: String
)

class SeriesData(val plot: String, val poster: String, val seasons: Map<Int, List<Episode>>)

class ListInfo(
    val id: String, var name: String, val type: String,
    val server: String, val user: String, val pass: String, val url: String
)

class Catalog {
    val live = ArrayList<Item>()
    val movies = ArrayList<Item>()
    val series = ArrayList<Item>()
    val byKey = HashMap<String, Item>()

    fun all(kind: Int): List<Item> = when (kind) {
        K_LIVE -> live
        K_MOVIE -> movies
        else -> series
    }

    fun index() {
        byKey.clear()
        for (l in listOf(live, movies, series)) for (x in l) byKey[x.key] = x
    }
}

class Hist(
    val key: String, val title: String, val poster: String, val url: String,
    val kind: Int, val pos: Long, val dur: Long, val time: Long
)

object Session {
    var catalog: Catalog? = null
    var info: ListInfo? = null
}
