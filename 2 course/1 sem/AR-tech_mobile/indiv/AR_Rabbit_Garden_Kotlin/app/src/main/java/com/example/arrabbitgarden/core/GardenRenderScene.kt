package com.example.arrabbitgarden.core

/** Неизменяемая копия объектов для отдельного EGL-потока. */
data class RenderObject(
    val kind: Kind,
    val pose: PlanePose,
    val height: Float,
    val rotationDegrees: Float = 15f,
    val appearing: Float = 1f,
    val flying: Float = 1f
) {
    enum class Kind { RABBIT, GRASS }
}

data class GardenRenderScene(val objects: List<RenderObject> = emptyList())
