package com.example.drillencoder

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The answers for inferences at these times. */
private fun IpsCounter.at(vararg times: Long) = times.map { count(it) }

/** Every answer that is not null, for one inference each [period] milliseconds. */
private fun IpsCounter.answers(period: Long, until: Long) = (period..until step period).mapNotNull { count(it) }

class IpsCounterNormalTest {

    @Test
    fun `the first second has no answer`() {
        assertEquals(listOf(null, null, null), IpsCounter(0).at(250, 500, 750))
    }

    @Test
    fun `10 inferences in a second are 10 IPS`() = assertEquals(listOf(10), IpsCounter(0).answers(100, 1000))

    @Test
    fun `a steady rate gives the same answer each second`() {
        assertEquals(List(5) { 4 }, IpsCounter(0).answers(250, 5000))
    }

    @Test
    fun `the count starts again after an answer`() {
        assertEquals(listOf(null, 2, null, null, 3), IpsCounter(0).at(500, 1000, 1300, 1600, 2000))
    }

    @Test
    fun `a faster rate shows one second later`() {
        val counter = IpsCounter(0)
        assertEquals(listOf(2, 2), counter.answers(500, 2000))
        assertEquals(listOf(20), (2050L..3000L step 50).mapNotNull { counter.count(it) })
    }

    @Test
    fun `a slower rate shows one second later`() {
        val counter = IpsCounter(0)
        assertEquals(listOf(20), counter.answers(50, 1000))
        assertEquals(listOf(2), listOf(1500L, 2000L).mapNotNull { counter.count(it) })
    }

    @Test
    fun `there is at most one answer in a second`() {
        val counter = IpsCounter(0)
        val times = (1L..10_000L).filter { counter.count(it) != null }
        assertEquals((1000L..10_000L step 1000).toList(), times)
    }

    @Test
    fun `no inference is lost or counted twice`() {
        val counter = IpsCounter(0)
        val random = Random(7)
        var now = 0L
        var open = 0
        var answered = 0
        repeat(1000) {
            now += random.nextInt(400)
            open++
            counter.count(now)?.let { assertEquals(open, it); answered += it; open = 0 }
        }
        assertEquals(1000, answered + open)
    }

    @Test
    fun `random times give the same answers as on main`() {
        for (longest in listOf(40, 300, 2500)) {
            val random = Random(8)
            val counter = IpsCounter(1000)
            val reference = MainReference().apply { lastIpsTimestamp = 1000 }
            var now = 1000L
            repeat(500) {
                now += random.nextInt(longest)
                assertEquals("inference $it at $now", reference.ips(now), counter.count(now))
            }
        }
    }
}

class IpsCounterEdgeTest {

    @Test
    fun `999 ms are too short and 1000 ms are enough`() {
        assertEquals(listOf(null, 2), IpsCounter(0).at(999, 1000))
        assertEquals(listOf(1), IpsCounter(0).at(1000))
    }

    @Test
    fun `an inference at the start does not divide by zero`() = assertNull(IpsCounter(5000).count(5000))

    @Test
    fun `one inference that takes 5 s shows as 1`() = assertEquals(listOf(1, 1), IpsCounter(0).at(5000, 10_000))

    @Test
    fun `TD-19 the answer is rounded up`() {
        // 333 ms are 3 IPS. The answer comes with the fourth inference, after 1332 ms, and says 4
        assertEquals(listOf(4, 4), IpsCounter(0).answers(333, 2664))
        assertEquals(listOf(2), IpsCounter(0).answers(900, 1800))
    }

    @Test
    fun `a pause counts into the window before it`() {
        val counter = IpsCounter(0)
        for (time in 100L..900L step 100) counter.count(time)
        assertEquals(10, counter.count(60_000))
    }

    @Test
    fun `inferences at the same moment all count`() {
        assertEquals(listOf(null, null, null, 4, null), IpsCounter(0).at(10, 10, 10, 1000, 1000))
    }

    @Test
    fun `a clock that is set back delays the answer and does not throw`() {
        val counter = IpsCounter(100_000)
        assertEquals(listOf(null, null), counter.at(50_000, 100_999))
        assertEquals(3, counter.count(101_000))
    }

    @Test
    fun `a clock that is set forward gives one early answer`() {
        assertEquals(listOf(null, 2, null), IpsCounter(0).at(100, 3_600_000, 3_600_100))
    }

    @Test
    fun `times of today work`() {
        val now = 1_797_984_000_000 // December 2026
        assertEquals(listOf(null, 2), IpsCounter(now).at(now + 500, now + 1000))
    }

    @Test
    fun `two counters do not share anything`() {
        val first = IpsCounter(0)
        val second = IpsCounter(0)
        repeat(5) { first.count(100) }
        assertEquals(1, second.count(1000))
        assertEquals(6, first.count(1000))
    }
}
