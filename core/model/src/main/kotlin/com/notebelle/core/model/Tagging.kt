package com.notebelle.core.model

data class Tag(
    val id: String,
    val name: String,
    val color: Int = 0xFFE8A33D.toInt(),
)

data class TagAssignment(
    val tagId: String,
    val targetType: TargetType,
    val targetId: String,
)

data class Favorite(
    val targetType: TargetType,
    val targetId: String,
    val sortOrder: Int = 0,
)
