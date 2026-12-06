/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.tetris.battery

import org.lineageos.settings.tetris.consent.PartsControlGate

private class PowerPort : ChargePowerPort {
    var saved = 0
    var selected = 15000
    var applied = 0
    var clock = 0L
    var readable = true
    var acknowledge = true
    var failWrite = false
    var writes = mutableListOf<Int>()
    override fun savedMw() = saved
    override fun selectedMw() = selected
    override fun readStatus(): String {
        check(readable)
        return "version=1 limit_mw=$applied ready=1 vbus_mv=5000 input_ua=950000 error=0\n"
    }
    override fun saveMw(mw: Int) {
        check(!failWrite)
        writes += mw
        saved = mw
        if (acknowledge) applied = mw
    }
    override fun selectMw(mw: Int) { selected = mw }
    override fun now() = clock
    override fun pause() { clock += 100 }
}

fun main() {
    var tests = 0
    fun test(name: String, action: () -> Unit) {
        PartsControlGate.allowed = true
        action(); tests++; println("PASS $name")
    }
    test("versioned status rejects malformed or inconsistent input") {
        val valid = PowerPort().readStatus()
        check(ChargePowerStatus.parse(valid)?.limitMw == 0)
        listOf("", valid.replace("version=1", "version=2"), valid.trim()+" limit_mw=0",
            valid.replace("ready=1", "ready=2"), valid.replace("limit_mw=0", "limit_mw=34500"),
            valid.replace("input_ua=950000", "input_ua=-1"), valid.replace("error=0", "error=1"),
            valid.replace("ready=1 ", "ready=1\n"), "x".repeat(257)).forEach {
            check(ChargePowerStatus.parse(it) == null) { it }
        }
    }
    test("enable and every slider step use milliwatts and survive recreation") {
        val port = PowerPort()
        for (watts in 5..33) {
            check(ChargePowerManager(port).apply(true, watts * 1000).successful)
            val after = ChargePowerManager(port).readState()
            check(after.enabled && after.confirmed && after.savedMw == watts * 1000)
        }
    }
    test("disabling remembers the last slider position") {
        val port = PowerPort(); val manager = ChargePowerManager(port)
        check(manager.apply(true, 7000).successful)
        check(manager.apply(false, 7000).successful)
        val after = ChargePowerManager(port).readState()
        check(!after.enabled && after.selectedMw == 7000 && port.applied == 0)
    }
    test("invalid or fractional-watt values never reach the driver") {
        val port = PowerPort(); val manager = ChargePowerManager(port)
        listOf(-1, 0, 4999, 5500, 33001, 34000, Int.MAX_VALUE).forEach {
            check(!manager.apply(true, it).successful)
        }
        check(port.writes.isEmpty())
    }
    test("absence of the matching kernel cannot falsely enable the control") {
        val port = PowerPort().apply { readable = false }
        check(!ChargePowerManager(port).apply(true, 15000).successful)
        check(port.writes.isEmpty())
    }
    test("no acknowledgement restores persisted selection and request") {
        val port = PowerPort(); val manager = ChargePowerManager(port)
        check(manager.apply(true, 15000).successful)
        port.acknowledge = false
        check(!manager.apply(true, 5000).successful)
        check(port.saved == 15000 && port.selected == 15000)
        check(port.writes.takeLast(2) == listOf(5000, 15000))
    }
    test("failed property writes do not report success") {
        val port = PowerPort().apply { failWrite = true }
        check(!ChargePowerManager(port).apply(true, 5000).successful)
        check(port.saved == 0)
    }
    test("consent gate blocks mutations but revocation can release a saved vote") {
        val port = PowerPort(); val manager = ChargePowerManager(port)
        check(manager.apply(true, 9000).successful)
        PartsControlGate.allowed = false
        check(!manager.apply(true, 12000).successful)
        check(port.saved == 9000)
        check(manager.disableForConsent())
        check(port.saved == 0 && port.selected == 9000)
    }
    test("a saved vote can be cleared even after booting an older kernel") {
        val port = PowerPort().apply { saved = 8000; readable = false }
        check(ChargePowerManager(port).disableForConsent())
        check(port.saved == 0)
    }
    test("a cable disconnect does not discard the saved ceiling") {
        val port = PowerPort(); val manager = ChargePowerManager(port)
        check(manager.apply(true, 11000).successful)
        repeat(3) { check(ChargePowerManager(port).readState().savedMw == 11000) }
        check(port.writes == listOf(11000))
    }
    println("PASS: $tests charging-power scenarios")
}
