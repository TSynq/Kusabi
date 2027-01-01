package app.kusabi.patches.line.privacy

import kotlin.test.Test
import kotlin.test.assertEquals

class RemoveLinkTrackingTest {
    @Test
    fun `tracking parameters are removed without changing other query text`() {
        val regex = Regex(TRACKING_QUERY_REGEX)
        val cases = listOf(
            "UTM_source=x&a=%2f" to "a=%2f",
            "a=%2F&gclid=1&b=x%26y" to "a=%2F&b=x%26y",
            "a=1&fbclid=2" to "a=1",
            "fbclid=2" to "",
            "utm_source=1&gclid&UTM_source=2" to "",
            "a=1&gclid&gclid=2&a=3&gclid" to "a=1&a=3",
            "my_utm_source=x&xsi=1&si=2&a" to "my_utm_source=x&xsi=1&si=2&a",
        )
        for ((query, expected) in cases) assertEquals(expected, regex.replace(query, ""), query)
    }

    @Test
    fun `sharing sites also remove standalone si parameters`() {
        val regex = Regex(SHARING_QUERY_REGEX)
        val cases = listOf(
            "SI=x&a=1" to "a=1",
            "a=1&si=x&b=2" to "a=1&b=2",
            "a=1&si" to "a=1",
            "si" to "",
            "a=1&si=x&si=y&utm_medium=z" to "a=1",
            "xsi=x&my_utm_source=y&a=%2f" to "xsi=x&my_utm_source=y&a=%2f",
        )
        for ((query, expected) in cases) assertEquals(expected, regex.replace(query, ""), query)
    }
}
