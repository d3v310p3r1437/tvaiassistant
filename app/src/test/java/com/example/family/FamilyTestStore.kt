package com.example.family

import com.example.companion.KeyValueStore

class FamilyTestStore : KeyValueStore {
    val map = mutableMapOf<String, String?>()
    override fun get(key: String) = map[key]
    override fun put(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}
