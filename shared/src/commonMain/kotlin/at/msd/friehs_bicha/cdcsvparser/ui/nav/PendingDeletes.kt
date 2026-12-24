package at.msd.friehs_bicha.cdcsvparser.ui.nav

/**
 * The history files swiped away whose undo time still runs: hidden from the
 * list, still on disk. An import of such a file means the user wants it, so
 * it calls the deletion off.
 */
class PendingDeletes {
    private val names = HashSet<String>()

    fun add(name: String) {
        names.add(name)
    }

    operator fun contains(name: String): Boolean = name in names

    val isEmpty: Boolean get() = names.isEmpty()

    /** The file stays: an undo, or an import of it. */
    fun callOff(name: String) {
        names.remove(name)
    }

    /** The undo time is over: true = delete the file now, false = it was called off. */
    fun due(name: String): Boolean = names.remove(name)
}
