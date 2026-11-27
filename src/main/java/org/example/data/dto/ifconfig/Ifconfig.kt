package org.example.data.dto.ifconfig

import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.databind.annotation.JsonNaming


/**
 * IP 정보 조회(위치 정보 조회)
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
data class Ifconfig(
    /**
     * IP 주소
     */
    val ip: String,
    /**
     * IP 주소(10진수)
     */
    val ipDecimal: Long? = null,
    /**
     * 국가명
     */
    val country: String? = null,
    /**
     * 국가 코드
     */
    val countryIso: String? = null,
    /**
     * EU 국가 여부
     */
    val countryEu: Boolean = false,
    /**
     * 지역명
     */
    val regionName: String? = null,
    /**
     * 지역 코드
     */
    val regionCode: String? = null,
    /**
     * 우편번호
     */
    val zipCode: String? = null,
    /**
     * 도시명
     */
    val city: String? = null,
    /**
     * 위도
     */
    val latitude: Double,
    /**
     * 경도
     */
    val longitude: Double,
    /**
     * 시간대
     */
    val timeZone: String? = null,
    val asn: String? = null,
    val asnOrg: String? = null,
    /**
     * User Agent 정보
     */
    val userAgent: UserAgent? = null,
)
