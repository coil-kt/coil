package coil3

import kotlin.test.Test
import kotlin.test.assertSame

class ExtrasTest {

    @Test
    fun plusReusesExtrasWhenEitherSideIsEmpty() {
        val extras = Extras.Builder().set(Extras.Key(0), 1).build()
        val empty = Extras.Builder().build()

        assertSame(extras, empty + extras)
        assertSame(extras, extras + empty)
    }
}
