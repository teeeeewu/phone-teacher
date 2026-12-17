package com.taewoo.phoneteacher.domain

/**
 * 시세 대상 기종 목록 (pipeline/models.csv 와 같은 key)
 * key = 기종_용량 → 용량별로 시세가 따로 계산됨
 * releasePrice: 국내 출고가 (모르면 null → 잔존율 표시 생략)
 */
data class PhoneModel(val key: String, val name: String, val storage: String, val releasePrice: Long?) {
    val label: String get() = "$name $storage"
}

object PhoneCatalog {
    val models = listOf(
        PhoneModel("galaxy-s23_256gb", "갤럭시 S23", "256GB", 1_155_000),
        PhoneModel("galaxy-s24_256gb", "갤럭시 S24", "256GB", 1_155_000),
        PhoneModel("galaxy-s25_256gb", "갤럭시 S25", "256GB", 1_155_000),
        PhoneModel("galaxy-zflip5_256gb", "갤럭시 Z플립5", "256GB", 1_399_200),
        PhoneModel("galaxy-zflip6_256gb", "갤럭시 Z플립6", "256GB", 1_485_000),
        PhoneModel("galaxy-a35_128gb", "갤럭시 A35", "128GB", null),
        PhoneModel("iphone-13_128gb", "아이폰 13", "128GB", null),
        PhoneModel("iphone-14_128gb", "아이폰 14", "128GB", 1_250_000),
        PhoneModel("iphone-15_128gb", "아이폰 15", "128GB", 1_250_000),
        PhoneModel("iphone-15pro_128gb", "아이폰 15 Pro", "128GB", 1_550_000),
        PhoneModel("iphone-5s_32gb", "아이폰 5s", "32GB", null),
        PhoneModel("iphone-6s_32gb", "아이폰 6s", "32GB", null),
        PhoneModel("iphone-se1_32gb", "아이폰 SE (1세대)", "32GB", null),
    )

    fun find(key: String): PhoneModel? = models.firstOrNull { it.key == key }
}
