package com.example

import com.example.shodan.InternetDbClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InternetDbClientTest {

    @Test
    fun acceptsRoutablePublicIpv4() {
        assertEquals("51.83.59.99", InternetDbClient.normalizePublicIpv4("51.83.59.99"))
        assertEquals("1.1.1.1", InternetDbClient.normalizePublicIpv4(" 1.1.1.1 "))
    }

    @Test
    fun rejectsPrivateLoopbackAndMalformedAddresses() {
        listOf(
            "10.0.0.1", "192.168.1.20", "172.16.5.5", "172.31.255.1", "127.0.0.1",
            "169.254.10.10", "100.64.0.1", "0.0.0.0", "224.0.0.1", "192.0.2.1",
            "256.1.1.1", "8.8.8", "not-an-ip", "8.8.8.8/24", "", "8.8.8.8; rm -rf"
        ).forEach { raw ->
            assertNull("Should reject $raw", InternetDbClient.normalizePublicIpv4(raw))
        }
    }
}
