package com.example.data.search


import com.example.data.security.SafetyReport
import com.example.data.security.SafetyRiskLevel

enum class SearchEngineProvider(val label: String, val subtitle: String) {
    WEB_DDG("Web", "DuckDuckGo sin rastreadores"),
    WIKIPEDIA_ES("Wikipedia ES", "Enciclopedia en español"),
    WIKIPEDIA_EN("Wikipedia EN", "English encyclopedia"),
}

data class SearchResultItem(
    val titulo: String,
    val url: String,
    val dominio: String,
    val resumen: String,
    val securityFlags: List<String>,
    val riskLevel: SafetyRiskLevel,
    val isPunycode: Boolean = false,
)

data class SafeSearchResponse(
    val provider: SearchEngineProvider,
    val query: String,
    val items: List<SearchResultItem>,
    val blockedLinksCount: Int,
    val sanitizedItemsCount: Int,
    val suspiciousItemsCount: Int,
)

data class SafePageContent(
    val url: String,
    val dominio: String,
    val titulo: String,
    val textoLimpio: String,
    val report: SafetyReport,
    val hiddenElementsRemoved: Int,
)
