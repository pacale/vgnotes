package com.notebelle.core.data

import com.notebelle.core.data.db.FavoriteDao
import com.notebelle.core.data.db.FavoriteEntity
import com.notebelle.core.model.Favorite
import com.notebelle.core.model.TargetType
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

@Singleton
class FavoriteRepository @Inject constructor(
    private val favoriteDao: FavoriteDao,
) {

    val favorites: Flow<List<Favorite>> = favoriteDao.favorites().map { list ->
        list.map { Favorite(TargetType.valueOf(it.targetType), it.targetId, it.sortOrder) }
    }

    fun isFavorite(type: TargetType, targetId: String): Flow<Boolean> =
        favoriteDao.isFavorite(type.name, targetId)

    suspend fun toggle(type: TargetType, targetId: String) {
        val exists = favoriteDao.isFavorite(type.name, targetId).first()
        if (exists) {
            favoriteDao.delete(type.name, targetId)
        } else {
            favoriteDao.insert(FavoriteEntity(type.name, targetId, favoriteDao.nextOrder()))
        }
    }
}
