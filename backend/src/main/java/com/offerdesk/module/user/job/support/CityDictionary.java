package com.offerdesk.module.user.job.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 城市字典：从 {@code resources/data/cities.json} 加载，替代原先手写的 63 个城市常量。
 *
 * <p>数据由 {@code docs/tools/gen-cities.py} 从公开行政区划数据集生成，共 700+ 条，
 * 覆盖直辖市、地级市、自治州/地区/盟与县级市。名称均已去掉结尾的“市”。
 *
 * <p>两级匹配策略：
 * <ul>
 *   <li><b>宽松</b>：直辖市与地级单位，出现名字即命中（如“杭州”“阿坝藏族羌族自治州”）；</li>
 *   <li><b>严格</b>：县级市必须带“市”字才命中，避免“合作”“同仁”“无为”这类
 *       常见词被误判成甘肃省合作市、青海省同仁市。</li>
 * </ul>
 *
 * <p>JSON 内各数组已按名称长度倒序排列，因此天然做到“长名优先”，
 * 不会出现“吉林”抢先匹配“吉林市”的情况。
 */
public final class CityDictionary {

    private static final List<String> LOOSE;
    private static final List<String> STRICT;

    static {
        JsonNode root;
        try (InputStream in = CityDictionary.class.getResourceAsStream("/data/cities.json")) {
            if (in == null) {
                throw new IllegalStateException("classpath 缺少 data/cities.json，请先执行 docs/tools/gen-cities.py");
            }
            root = new ObjectMapper().readTree(in);
        } catch (IOException ex) {
            throw new IllegalStateException("加载城市字典失败", ex);
        }
        LOOSE = read(root, "municipalities", "prefectures");
        STRICT = read(root, "countyCities");
    }

    private CityDictionary() {
    }

    private static List<String> read(JsonNode root, String... fields) {
        List<String> names = new ArrayList<>();
        for (String field : fields) {
            for (JsonNode node : root.path(field)) {
                names.add(node.asText());
            }
        }
        return List.copyOf(names);
    }

    /**
     * 在一行文本里找城市名，命中返回城市名，未命中返回 null。
     *
     * @param line 待检查的一行文本，可能为 null
     */
    public static String match(String line) {
        if (line == null || line.isEmpty()) {
            return null;
        }
        for (String city : LOOSE) {
            if (line.contains(city)) {
                return city;
            }
        }
        for (String city : STRICT) {
            if (line.contains(city + "市")) {
                return city;
            }
        }
        return null;
    }

    /** 字典总条数，供健康检查或日志使用。 */
    public static int size() {
        return LOOSE.size() + STRICT.size();
    }
}
