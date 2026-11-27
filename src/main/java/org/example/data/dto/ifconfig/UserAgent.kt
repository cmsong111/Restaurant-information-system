package org.example.data.dto.ifconfig

import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.fasterxml.jackson.databind.annotation.JsonNaming


/**
 * 접속 Agent 정보
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy::class)
data class UserAgent(
    val product: String? = null,
    val version: String? = null,
    val comment: String? = null,
    val rawValue: String? = null,
)
