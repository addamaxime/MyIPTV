package com.myiptv.tv.data.db

import com.myiptv.tv.domain.model.Account
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.HideRule
import com.myiptv.tv.domain.model.SearchResult
import com.myiptv.tv.domain.model.StreamItem

fun AccountEntity.toDomain() = Account(
    id = id,
    name = name,
    type = type,
    serverUrl = serverUrl,
    isActive = isActive,
    status = status,
    expDate = expDate,
    maxConnections = maxConnections,
    activeConnections = activeConnections,
    lastRefreshAt = lastRefreshAt,
    createdAt = createdAt,
)

fun CategoryEntity.toDomain() = Category(
    id = id,
    accountId = accountId,
    type = type,
    remoteId = remoteId,
    originalName = name,
    normName = normName,
    displayName = customName?.takeIf { it.isNotBlank() } ?: name,
    customName = customName,
    isHidden = isHidden,
    isFavorite = isFavorite,
    favOrder = favOrder,
    channelCount = channelCount,
)

fun StreamEntity.toDomain() = StreamItem(
    id = id,
    accountId = accountId,
    type = type,
    remoteId = remoteId,
    categoryRemoteId = categoryRemoteId,
    name = name,
    normName = normName,
    icon = icon,
    num = num,
    epgChannelId = epgChannelId,
    tvArchive = tvArchive,
    containerExt = containerExt,
    directUrl = directUrl,
    rating = rating,
)

fun SearchRow.toDomain() = SearchResult(item = stream.toDomain(), categoryName = categoryName)

fun HideRuleEntity.toDomain() = HideRule(id = id, keyword = keyword, normKeyword = normKeyword)
