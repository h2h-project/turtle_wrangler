package org.hopeturtles.wrangler.shore

import org.hopeturtles.wrangler.ble.LatLon
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app API v2 answers as hopeturtles.org shapes them (appApiController.js). */
class ShoreJsonTest {
    @Test fun session() {
        val s = ShoreJson.session(JSONObject("""
            {"ok":true,"token":"abc_DEF-123","expires_at":1800000000,
             "user":{"buwana_id":77,"first_name":"Russ","earthling_emoji":"🐢","admin":true}}
        """))
        assertEquals("abc_DEF-123", s.token)
        assertEquals(ShoreUser(77, "Russ", "🐢", true), s.user)
    }

    @Test fun absentKeysAreNull() {
        val t = ShoreJson.turtles(JSONObject("""
            {"ok":true,"turtles":[{"turtle_id":18,"name":"Applemore","machine_state":"SAFE"},
              {"turtle_id":19,"name":"Kilbride","last_report_at":1792022400,"lat":56.1,"lon":-5.5,"ina_batt_pct":65}]}
        """))
        assertEquals(2, t.size)
        assertNull(t[0].at); assertNull(t[0].lastReportAt); assertNull(t[0].battPct); assertNull(t[0].missionName)
        assertEquals(LatLon(56.1, -5.5), t[1].at)
        assertEquals(65.0, t[1].battPct!!, 0.0)
    }

    @Test fun detailKeepsTheTurtlesSignAndFallsBackToTheLastFix() {
        val d = ShoreJson.detail(JSONObject("""
            {"ok":true,
             "turtle":{"turtle_id":18,"name":"Applemore","mission":{"name":"Gaza","lat":31.5,"lon":34.4},
                       "set_destination":[56.1,-5.1],"set_arrival":[56.2,-5.2]},
             "reading":{"recorded_at":1000,"received_at":1005,"machine_state":"ACQUIRE",
                        "values":{"ina_current_ma":-120.5,"ina_batt_pct":64,"note":"text"},
                        "flags":{"journey_id":900,"auto_log":true}},
             "last_fix":{"recorded_at":900,"lat":56.0,"lon":-5.0}}
        """))
        assertEquals(LatLon(31.5, 34.4), d.mission)
        assertEquals(LatLon(56.1, -5.1), d.setDestination)
        assertNull(d.setDeparture)
        val r = d.reading!!
        assertEquals(-120.5, r.values["ina_current_ma"]!!, 0.0)     // negative = charging, untouched
        assertFalse("note" in r.values)                              // non-numbers are skipped
        assertEquals(900L, r.journeyId)
        assertNull(r.at)
        assertEquals(LatLon(56.0, -5.0), d.position)                 // no fix in the reading: the last one
    }

    @Test fun noReadingYet() {
        val d = ShoreJson.detail(JSONObject("""{"ok":true,"turtle":{"turtle_id":5,"name":"New"}}"""))
        assertNull(d.reading); assertNull(d.position); assertNull(d.mission)
    }

    @Test fun track() {
        val p = ShoreJson.track(JSONObject("""
            {"ok":true,"points":[{"recorded_at":1,"lat":1.0,"lon":2.0,"journey_id":900},
              {"recorded_at":2,"lat":1.1,"lon":2.1},{"recorded_at":3}]}
        """))
        assertEquals(2, p.size)
        assertEquals(900L, p[0].journeyId)
        assertNull(p[1].journeyId)
    }

    @Test fun loggedOutIsOnly401() {
        assertTrue(ShoreError("invalid_token", 401).loggedOut)
        assertFalse(ShoreError("turtle_not_found", 404).loggedOut)
        assertFalse(ShoreError("offline").loggedOut)
    }
}
