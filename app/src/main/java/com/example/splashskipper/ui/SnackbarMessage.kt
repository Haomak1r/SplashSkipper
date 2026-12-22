package com.example.splashskipper.ui

/** One-shot snackbar request used by screens and the root scaffold. */
data class SnackbarMessage(
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)
