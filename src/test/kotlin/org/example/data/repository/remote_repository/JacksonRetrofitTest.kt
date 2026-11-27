package org.example.data.repository.remote_repository

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.example.data.dto.NaverApi
import org.example.data.dto.review.ReviewRequestDto
import org.example.data.dto.store.FoodType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.net.InetAddress

class JacksonRetrofitTest {
    @Test
    fun `Retrofit reads the Kotlin restaurant list and tolerates new fields`() {
        MockWebServer().use { server ->
            server.start(InetAddress.getLoopbackAddress(), 0)
            server.enqueue(
                jsonResponse(
                    """
                    [
                      {
                        "id": 71,
                        "name": "부산식당",
                        "image": "",
                        "location": "부산",
                        "category": "KOREAN",
                        "businessHour": "11:00–20:00",
                        "description": "한식",
                        "extraField": "ignored"
                      }
                    ]
                    """.trimIndent()
                )
            )
            val repository = createApiRetrofit(server.url("/").toString())
                .create(StoreRemoteRepository::class.java)

            val restaurant = checkNotNull(repository.getStoreList(null, null).execute().body()).single()

            assertEquals(71L, restaurant.id)
            assertEquals("부산식당", restaurant.name)
            assertEquals(FoodType.KOREAN, restaurant.category)
            assertEquals("11:00–20:00", restaurant.businessHour)
        }
    }

    @Test
    fun `location fields use snake case and optional details may be absent`() {
        MockWebServer().use { server ->
            server.start(InetAddress.getLoopbackAddress(), 0)
            server.enqueue(
                jsonResponse(
                    """
                    {
                      "ip": "192.0.2.1",
                      "country_iso": "KR",
                      "region_name": "Busan",
                      "latitude": 35.1796,
                      "longitude": 129.0756,
                      "user_agent": {"raw_value": "test agent"}
                    }
                    """.trimIndent()
                )
            )
            val repository = createApiRetrofit(server.url("/").toString())
                .create(LocationRemoteRepository::class.java)

            val location = checkNotNull(repository.getIp().execute().body())

            assertEquals("KR", location.countryIso)
            assertEquals("Busan", location.regionName)
            assertEquals(35.1796, location.latitude)
            assertEquals("test agent", location.userAgent?.rawValue)
            assertNull(location.zipCode)
        }
    }

    @Test
    fun `Retrofit omits null request fields`() {
        val repository = createApiRetrofit("https://example.test/")
            .create(ReviewRemoteRepository::class.java)
        val request = repository.createReview(
            71,
            ReviewRequestDto("좋아요", "다시 방문하고 싶어요", image = null, score = 5),
            "Bearer test-token"
        ).request()

        val body = Buffer()
        checkNotNull(request.body).writeTo(body)
        val json = apiJsonMapper.readTree(body.readUtf8())

        assertEquals("좋아요", json["title"].asText())
        assertEquals(5, json["score"].asInt())
        assertFalse(json.has("image"))
    }

    @Test
    fun `Naver configuration maps the existing header names`() {
        val credentials = apiJsonMapper.readValue(
            """{"X-NCP-APIGW-API-KEY-ID":"test-id","X-NCP-APIGW-API-KEY":"test-key"}""",
            NaverApi::class.java
        )

        assertEquals("test-id", credentials.apiKeyId)
        assertEquals("test-key", credentials.apiKey)
    }

    private fun jsonResponse(body: String): MockResponse =
        MockResponse.Builder()
            .addHeader("Content-Type", "application/json")
            .body(body)
            .build()
}
