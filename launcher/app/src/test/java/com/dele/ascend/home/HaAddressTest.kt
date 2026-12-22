package com.dele.ascend.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HaAddressTest {
    private fun ok(typed: String, base: String) = assertEquals(typed, HaAddress.Ok(base), HaAddress.parse(typed))
    private fun bad(typed: String) = assertTrue("$typed should be refused", HaAddress.parse(typed) is HaAddress.Bad)

    @Test fun `home addresses may use http and get the usual port`() {
        ok("homeassistant.local", "http://homeassistant.local:8123")
        ok(" 192.168.1.20 ", "http://192.168.1.20:8123")
        ok("10.0.0.5:9000", "http://10.0.0.5:9000")
        ok("http://homeassistant:8123/lovelace/0", "http://homeassistant:8123")
        ok("http://172.31.0.4", "http://172.31.0.4")
        ok("http://[fd12::1]:8123", "http://[fd12::1]:8123")
    }

    @Test fun `anywhere else is https`() {
        ok("myhome.example.com", "https://myhome.example.com")
        ok("https://myhome.example.com:8443/", "https://myhome.example.com:8443")
        ok("HTTPS://Home.Example.com:443", "https://home.example.com")
    }

    @Test fun `a sign-in is never sent in the clear over the internet`() {
        listOf("http://myhome.example.com", "http://8.8.8.8:8123", "http://172.32.0.1", "http://134744072", "http://192.168.1.20.example.com",
            "http://local.example.com", "http://[2001:db8::1]:8123").forEach(::bad)
    }

    @Test fun `nonsense is refused`() = listOf("", "ftp://192.168.1.2", "javascript:alert(1)", "http://", "http://me:pw@192.168.1.2", "not an address", "192.168.1.2:99999").forEach(::bad)
}
