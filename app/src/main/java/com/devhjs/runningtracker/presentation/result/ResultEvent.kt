package com.devhjs.runningtracker.presentation.result

sealed interface ResultEvent {
    data class Navigate(val route: String) : ResultEvent
    data object StopService : ResultEvent
    data class OpenUrl(val url: String) : ResultEvent
}
