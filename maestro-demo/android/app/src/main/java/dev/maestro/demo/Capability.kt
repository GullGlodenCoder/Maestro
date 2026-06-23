package dev.maestro.demo
import android.app.Activity
data class Capability(
    val key: String, val title: String, val category: String,
    val target: Class<out Activity>,
)
