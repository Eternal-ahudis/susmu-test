package ru.susmu.test.core.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RussianSnowballStemmerTest {

    private val stemmer = RussianSnowballStemmer()

    @Test
    fun `stems russian nouns across grammatical cases to identical stem`() {
        val base = stemmer.stem("аорта")
        assertEquals(base, stemmer.stem("аорты"))
        assertEquals(base, stemmer.stem("аорте"))
        assertEquals(base, stemmer.stem("аорту"))
        assertEquals(base, stemmer.stem("аортой"))
        assertEquals(base, stemmer.stem("Аортах"))
    }

    @Test
    fun `stems adjectives across gender and number`() {
        val base = stemmer.stem("легочный")
        assertEquals(base, stemmer.stem("лёгочная"))
        assertEquals(base, stemmer.stem("легочное"))
        assertEquals(base, stemmer.stem("легочные"))
        assertEquals(base, stemmer.stem("легочного"))
        assertEquals(base, stemmer.stem("легочными"))
    }

    @Test
    fun `stems multi-word medical phrases normalized with yo to e`() {
        val phrase1 = stemmer.stemPhrase("Артериальное давление")
        val phrase2 = stemmer.stemPhrase("артериальному давлению")
        assertEquals(phrase1, phrase2)

        assertEquals(
            stemmer.stemPhrase("жёлчный пузырь"),
            stemmer.stemPhrase("желчного пузыря")
        )
    }
}
