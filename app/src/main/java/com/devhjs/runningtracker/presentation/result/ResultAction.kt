package com.devhjs.runningtracker.presentation.result

sealed interface ResultAction {
    data object OnSaveClick : ResultAction
    data object OnDiscardDismiss : ResultAction
    data object OnDiscardConfirm : ResultAction
    data object OnDiscardClick : ResultAction
    data class OnCoupangClick(val url: String) : ResultAction
}
