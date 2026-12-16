package xland.gradle.fiij.v4.engine

internal fun interface IdentifierFactory {
    fun next(): String
}

internal fun newIdentifierFactory() : IdentifierFactory {
    val itr = IdentifierSequence.iterator()
    return IdentifierFactory { itr.next() }
}

private object IdentifierSequence: Sequence<String> {
    private val alphabet = ('a'..'z').map(Char::toString)

    override fun iterator(): Iterator<String> = iterator {
        var length = 1
        while (true) {
            val indices = IntArray(length)
            while (true) {
                yield(indices.joinToString("") { alphabet[it] })
                // increment the "odometer" of indices (base 26)
                var i = length - 1
                while (i >= 0 && indices[i] == 25) {
                    indices[i] = 0
                    i--
                }
                if (i < 0) break
                indices[i]++
            }
            length++
        }
    }
}