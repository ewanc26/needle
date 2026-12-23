package uk.ewancroft.needle.shared.space

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class EndpointsTest {
    @Test
    fun productionIsUnchanged() {
        assertEquals("https://plc.directory", Endpoints.PRODUCTION.plcDirectory)
        assertEquals("https://public.api.bsky.app", Endpoints.PRODUCTION.handleResolver)
    }

    @Test
    fun overriddenEndpointsReplaceBothProductionServers() = runTest {
        val network = FakeNetwork().apply {
            plcHost = "plc.sandbox.example"
            noWellKnown = true
        }
        val endpoints = Endpoints("https://plc.sandbox.example", "https://resolver.sandbox.example")

        CircleReader(network.client, endpoints).read(HANDLE)

        val hosts = network.requests.map { it.url.host }.toSet()
        assertTrue("plc.sandbox.example" in hosts)
        assertTrue("resolver.sandbox.example" in hosts)
        assertTrue(hosts.none { it == "plc.directory" || it == "public.api.bsky.app" })
    }
}
