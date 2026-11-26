package com.offerdesk.module.user.job.support;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CityDictionaryTest {

    @Test
    void loadsFullDictionary() {
        // 原来只有 63 个城市，现在应是 700+ 条
        assertTrue(CityDictionary.size() > 700, "城市字典条数异常：" + CityDictionary.size());
    }

    @Test
    void matchesPrefectureLevelCities() {
        assertEquals("杭州", CityDictionary.match("工作地点：杭州"));
        assertEquals("莆田", CityDictionary.match("base 莆田，接受出差"));
        assertEquals("赣州", CityDictionary.match("赣州分公司"));
        assertEquals("阿坝藏族羌族自治州", CityDictionary.match("阿坝藏族羌族自治州·马尔康"));
    }

    @Test
    void matchesCountyLevelOnlyWithCitySuffix() {
        assertEquals("义乌", CityDictionary.match("义乌市北苑街道"));
        assertEquals("昆山", CityDictionary.match("江苏省昆山市"));
        // 裸名不命中，避免误判
        assertNull(CityDictionary.match("小商品之都义乌"));
    }

    @Test
    void doesNotMatchCommonWords() {
        // “合作”“同仁”“无为”都是县级市名，裸名必须不命中
        assertNull(CityDictionary.match("需要与产品团队紧密合作"));
        assertNull(CityDictionary.match("同仁堂大药房"));
        assertNull(CityDictionary.match("顺其自然，无为而治"));
    }

    @Test
    void returnsNullForEmptyInput() {
        assertNull(CityDictionary.match(null));
        assertNull(CityDictionary.match(""));
    }
}
