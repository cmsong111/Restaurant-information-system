package org.example.data.dto

import com.fasterxml.jackson.annotation.JsonProperty

data class NaverApi(
    @JsonProperty("X-NCP-APIGW-API-KEY-ID")
    val apiKeyId: String,

    @JsonProperty("X-NCP-APIGW-API-KEY")
    val apiKey: String
) {
    override fun toString(): String {
        return "NaverApi(apiKeyId='$apiKeyId', apiKey='$apiKey')"
    }
}

