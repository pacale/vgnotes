package com.notebelle.core.data.network

import java.io.IOException
import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanCleartextPolicyTest {

    @Test
    fun httpsIsAlwaysAllowed() {
        LanCleartextPolicy.requireHttpsOrPrivateLan("https://generativelanguage.googleapis.com/v1beta/models")
        LanCleartextPolicy.requireHttpsOrPrivateLan("https://cloud.example.com/remote.php/dav/")
    }

    @Test
    fun privateLanHttpIsAllowed() {
        LanCleartextPolicy.requireHttpsOrPrivateLan("http://127.0.0.1:11434/v1")
        LanCleartextPolicy.requireHttpsOrPrivateLan("http://localhost:11434/v1")
        LanCleartextPolicy.requireHttpsOrPrivateLan("http://192.168.1.10:11434/v1")
        LanCleartextPolicy.requireHttpsOrPrivateLan("http://10.0.0.5:8080/dav/")
        LanCleartextPolicy.requireHttpsOrPrivateLan("http://172.16.0.12:1234/v1")
        LanCleartextPolicy.requireHttpsOrPrivateLan("http://100.64.1.5:11434/v1")
    }

    @Test(expected = IOException::class)
    fun publicIpHttpIsBlocked() {
        LanCleartextPolicy.requireHttpsOrPrivateLan("http://8.8.8.8/v1/models")
    }

    @Test(expected = IOException::class)
    fun fileSchemeIsBlocked() {
        LanCleartextPolicy.requireHttpsOrPrivateLan("file:///etc/passwd")
    }

    @Test
    fun addressClassificationMatchesRfc1918AndPublic() {
        assertTrue(LanCleartextPolicy.isPrivateOrLoopbackAddress(InetAddress.getByName("192.168.0.1")))
        assertTrue(LanCleartextPolicy.isPrivateOrLoopbackAddress(InetAddress.getByName("10.1.2.3")))
        assertTrue(LanCleartextPolicy.isPrivateOrLoopbackAddress(InetAddress.getByName("172.31.255.1")))
        assertTrue(LanCleartextPolicy.isPrivateOrLoopbackAddress(InetAddress.getByName("127.0.0.1")))
        assertFalse(LanCleartextPolicy.isPrivateOrLoopbackAddress(InetAddress.getByName("1.1.1.1")))
        assertFalse(LanCleartextPolicy.isPrivateOrLoopbackAddress(InetAddress.getByName("172.32.0.1")))
    }
}
