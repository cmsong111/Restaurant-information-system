package org.example.data.repository.remote_repository

import retrofit2.Retrofit
import retrofit2.converter.jackson.JacksonConverterFactory

internal fun createApiRetrofit(baseUrl: String): Retrofit =
    Retrofit.Builder()
        .baseUrl(baseUrl)
        .addConverterFactory(JacksonConverterFactory.create(apiJsonMapper))
        .build()

/**
 * Retrofit 객체를 제공하는 싱글톤 객체
 * Retrofit 객체를 생성하고 필요한 Repository를 생성하여 제공한다.
 */
object RetrofitProvider {
    /** Server Base URL
     * 서버 주소가 변경되면 이곳만 변경하면 된다.
     */
    private const val BASE_URL = "http://localhost:8080"
    
    private val mainServer = createApiRetrofit(BASE_URL)


    private val locationServer = createApiRetrofit("https://ifconfig.co/")

    /** User 관련 API 호출 Repository */
    val userRetrofit: UserRemoteRepository = mainServer.create(UserRemoteRepository::class.java)

    /** Store 관련 API 호출 Repository */
    val storeRetrofit: StoreRemoteRepository = mainServer.create(StoreRemoteRepository::class.java)

    /** Review 관련 API 호출 Repository */
    val reviewRetrofit: ReviewRemoteRepository = mainServer.create(ReviewRemoteRepository::class.java)

    /** Menu 관련 API 호출 Repository */
    val menuRetrofit: MenuRemoteRepository = mainServer.create(MenuRemoteRepository::class.java)

    /** Location 관련 API 호출 Repository */
    val locationRepository: LocationRemoteRepository = locationServer.create(LocationRemoteRepository::class.java)
}
