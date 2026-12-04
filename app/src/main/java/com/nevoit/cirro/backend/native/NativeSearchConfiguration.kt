package com.nevoit.cirro.backend.native

import com.nevoit.cirro.BuildConfig
import com.nevoit.cirro.data.model.SearchConfiguration
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

private val SearchConfigurationJson = Json { ignoreUnknownKeys = true }

// 搜索配置在构建时嵌入，读取时不初始化 JNI 或访问磁盘、网络。
internal val NativeSearchConfiguration = SearchConfigurationJson.decodeFromJsonElement<SearchConfiguration>(
    SearchConfigurationJson.parseToJsonElement(BuildConfig.NATIVE_SOURCE_CONFIGURATION).jsonObject.getValue("search"),
)
