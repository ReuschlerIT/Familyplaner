package de.reuschlerit.familyplaner.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WeatherDetailsTest {
    private val now = 1_800_000_000_000L // Sekunden: 1_800_000_000

    private val forecast = """
        {"current":{"temperature_2m":4.2,"apparent_temperature":1.1,"weather_code":0,"is_day":0,"relative_humidity_2m":86,
          "dew_point_2m":2.0,"pressure_msl":1020.5,"wind_speed_10m":16.0,"wind_direction_10m":200,"wind_gusts_10m":30.0,
          "visibility":16000,"uv_index":0.0,"cloud_cover":10},
         "hourly":{"time":[1799989200,1799992800,1799996400,1800000000,1800003600],
          "temperature_2m":[5,5,4.5,4,3.5],"weather_code":[0,0,1,2,3],"precipitation_probability":[0,2,2,5,10],
          "is_day":[0,0,0,0,0],"pressure_msl":[1024,1023,1022,1020.5,1020]},
         "daily":{"time":[1799884800,1799971200,1800057600],"weather_code":[3,0,61],"temperature_2m_max":[11,11,8],
          "temperature_2m_min":[4,4,4],"precipitation_probability_max":[0,6,60],"precipitation_sum":[0,0,3.2],
          "sunrise":[1799913180,1799999580,1800085980],"sunset":[1799942940,1800029340,1800115740],"uv_index_max":[1.2,1.1,0.8]}}
    """.trimIndent()

    private val air = """{"current":{"european_aqi":18,"pm10":9.5,"pm2_5":5.1,"birch_pollen":0.0,"grass_pollen":12.0,"alder_pollen":null}}"""

    @Test
    fun parsesDetails() {
        val d = WeatherService.parseDetails(forecast, air, "Erfurt", 50.98, 11.03, "UTC", now)
        assertEquals(4.2, d.temp)
        assertEquals(1.1, d.feelsLike)
        assertEquals(false, d.isDay)
        assertEquals(86, d.humidity)
        assertEquals(200, d.windDirection)
        // Stunden beginnen mit der laufenden Stunde
        assertEquals(now, d.hours.first().at)
        // Luftdruck vor 3 Stunden 1024 → fällt um 3,5 hPa
        assertEquals(-3.5, d.pressureTrend)
        assertEquals(3, d.days.size)
        assertNotNull(d.days[1].sunrise)
        assertEquals(18, d.airQuality)
        assertEquals(12.0, d.pollen["grass"])
        assertTrue("alder" !in d.pollen)
    }

    @Test
    fun worksWithoutAirQuality() {
        val d = WeatherService.parseDetails(forecast, null, "Erfurt", 50.98, 11.03, "UTC", now)
        assertEquals(null, d.airQuality)
        assertTrue(d.pollen.isEmpty())
    }
}
