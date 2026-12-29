package com.desarrollodroide.model


data class Tag (
    val id: Int,
    val name: String,
    val selected: Boolean,
    val nBookmarks: Int
){
    constructor(
        id: Int,
        name: String
    ) : this(id, name, false, 0)

}
