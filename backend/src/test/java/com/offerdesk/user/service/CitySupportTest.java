package com.offerdesk.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CitySupportTest {

    @Test
    void extractsCityFromFullRegion() {
        assertEquals("广州", CitySupport.cityOf("广东省 广州市 天河区"));
        assertEquals("广州", CitySupport.cityOf("广东省广州市天河区"));
        assertEquals("北京", CitySupport.cityOf("北京市 北京市 朝阳区"));
    }

    @Test
    void keepsCityAndLegacyValuesWorking() {
        assertEquals("广州", CitySupport.cityOf("广州市"));
        assertEquals("广州", CitySupport.cityOf("广州"));
        assertEquals("香港", CitySupport.cityOf("香港特别行政区 香港 九龙城区"));
    }

    @Test
    void handlesEmptyValues() {
        assertEquals("", CitySupport.cityOf(null));
        assertEquals("", CitySupport.cityOf("  "));
    }
}
