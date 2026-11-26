package com.offerdesk.common.dictionary;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeywordDictionaryTest {

    @Test
    void loadsAllThreeSections() {
        // 技能词会持续扩充，这里只保证"没有退回成少数几条"，不锁死具体数量
        assertTrue(KeywordDictionary.skillWords().size() >= 250,
                "技能词数量异常：" + KeywordDictionary.skillWords().size());
        assertEquals(20, KeywordDictionary.techKeywords().size());
        assertEquals(20, KeywordDictionary.skillKeywords().size());
    }

    @Test
    void coversNonTechIndustries() {
        // 简历优化面向所有行业，不能只有计算机相关
        assertTrue(KeywordDictionary.skillWords().contains("会计"));
        assertTrue(KeywordDictionary.skillWords().contains("招聘"));
        assertTrue(KeywordDictionary.skillWords().contains("报关"));
        assertTrue(KeywordDictionary.skillWords().contains("临床"));
        assertTrue(KeywordDictionary.skillWords().contains("教案"));
        assertTrue(KeywordDictionary.skillWords().contains("solidworks"));
        assertTrue(KeywordDictionary.skillWords().contains("photoshop"));
    }

    @Test
    void preservesOriginalCase() {
        // 调用方 containsAny 不转小写，大小写必须原样保留
        assertTrue(KeywordDictionary.techKeywords().contains("Java"));
        assertTrue(KeywordDictionary.techKeywords().contains("iOS"));
        assertTrue(KeywordDictionary.skillKeywords().contains("MySQL"));
        assertFalse(KeywordDictionary.techKeywords().contains("java"));
    }

    @Test
    void keepsSectionsSeparate() {
        // 三份词表语义不同，不能混
        assertFalse(KeywordDictionary.techKeywords().contains("熟悉"));
        assertTrue(KeywordDictionary.skillKeywords().contains("熟悉"));

        assertTrue(KeywordDictionary.skillWords().contains("java"));
        assertFalse(KeywordDictionary.skillWords().contains("熟悉"));
    }

    @Test
    void returnsImmutableLists() {
        List<String> words = KeywordDictionary.skillWords();
        assertTrue(words.size() >= 250);
        org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
                () -> words.add("x"));
    }
}
