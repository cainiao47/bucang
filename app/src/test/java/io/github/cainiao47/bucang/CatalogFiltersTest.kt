package io.github.cainiao47.bucang

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogFiltersTest {
    @Test fun removingParentFilterAlsoRemovesItsType() {
        val filters = CatalogFilters(origin = "国产", category = "衬/辅棉", type = "中统 - 520", storage = "抽屉")
        val tokens = filters.removable().toMap()
        assertEquals(filters.copy(origin = "全部", type = "全部"), tokens["来源 · 国产"])
        assertEquals(filters.copy(category = "全部", type = "全部"), tokens["分类 · 衬/辅棉"])
        assertEquals(filters.copy(type = "全部"), tokens["类型 · 中统 - 520"])
    }
}
