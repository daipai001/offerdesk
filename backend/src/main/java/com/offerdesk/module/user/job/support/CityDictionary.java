package com.offerdesk.module.user.job.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.offerdesk.common.dictionary.ReloadableJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 城市字典：优先从 {@code DICTIONARY_DIR/cities.json} 加载，30 秒缓存；
 * 外部文件不存在时回退 classpath {@code resources/data/cities.json}。
 *
 * <p>两级匹配策略：
 * <ul>
 *   <li><b>宽松</b>：直辖市与地级单位，出现名字即命中（如“杭州”“阿坝藏族羌族自治州”）；</li>
 *   <li><b>严格</b>：县级市必须带“市”字才命中，避免“合作”“同仁”“无为”这类
 *       常见词被误判成甘肃省合作市、青海省同仁市。</li>
 * </ul>
 * 另外支持英文 JD 常见城市名（Shanghai / Beijing / Remote 等）。</p>
 */
public final class CityDictionary {

    private static final long TTL_MILLIS = 30_000L;

    /** 英文 JD 常见城市名 -> 中文城市名；按英文单词边界匹配，避免 Xian 命中 Xiang。 */
    private static final Map<String, String> ENGLISH = Map.ofEntries(
            Map.entry("beijing", "北京"),
            Map.entry("shanghai", "上海"),
            Map.entry("shenzhen", "深圳"),
            Map.entry("guangzhou", "广州"),
            Map.entry("hangzhou", "杭州"),
            Map.entry("chengdu", "成都"),
            Map.entry("wuhan", "武汉"),
            Map.entry("nanjing", "南京"),
            Map.entry("xian", "西安"),
            Map.entry("suzhou", "苏州"),
            Map.entry("chongqing", "重庆"),
            Map.entry("changsha", "长沙"),
            Map.entry("xiamen", "厦门"),
            Map.entry("hefei", "合肥"),
            Map.entry("zhengzhou", "郑州"),
            Map.entry("tianjin", "天津"),
            Map.entry("qingdao", "青岛"),
            Map.entry("dalian", "大连"),
            Map.entry("zhuhai", "珠海"),
            Map.entry("dongguan", "东莞"),
            Map.entry("foshan", "佛山"),
            Map.entry("ningbo", "宁波"),
            Map.entry("wuxi", "无锡"),
            Map.entry("fuzhou", "福州"),
            Map.entry("jinan", "济南"),
            Map.entry("kunming", "昆明"),
            Map.entry("nanchang", "南昌"),
            Map.entry("guiyang", "贵阳"),
            Map.entry("shenyang", "沈阳"),
            Map.entry("changchun", "长春"),
            Map.entry("harbin", "哈尔滨"),
            Map.entry("haikou", "海口"),
            Map.entry("lanzhou", "兰州"),
            Map.entry("urumqi", "乌鲁木齐"),
            Map.entry("nanning", "南宁"),
            Map.entry("hong kong", "香港"),
            Map.entry("remote", "远程"));

    private static volatile Snapshot snapshot;
    private static volatile long loadedAt;

    private CityDictionary() {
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
        Snapshot current = current();
        for (String city : current.loose()) {
            if (line.contains(city)) {
                return city;
            }
        }
        for (String city : current.strict()) {
            if (line.contains(city + "市")) {
                return city;
            }
        }
        String lower = line.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : ENGLISH.entrySet()) {
            if (containsWord(lower, entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    /** 字典总条数，供健康检查或日志使用。 */
    public static int size() {
        Snapshot current = current();
        return current.loose().size() + current.strict().size() + ENGLISH.size();
    }

    private static Snapshot current() {
        long now = System.currentTimeMillis();
        Snapshot cached = snapshot;
        if (cached != null && now - loadedAt < TTL_MILLIS) {
            return cached;
        }
        synchronized (CityDictionary.class) {
            if (snapshot != null && now - loadedAt < TTL_MILLIS) {
                return snapshot;
            }
            snapshot = load();
            loadedAt = now;
            return snapshot;
        }
    }

    private static Snapshot load() {
        JsonNode root = ReloadableJson.read("cities.json", "/data/cities.json");
        return new Snapshot(read(root, "municipalities", "prefectures"),
                read(root, "countyCities"));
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

    private static boolean containsWord(String text, String word) {
        int index = text.indexOf(word);
        while (index >= 0) {
            boolean leftOk = index == 0 || !isAsciiWord(text.charAt(index - 1));
            int end = index + word.length();
            boolean rightOk = end >= text.length() || !isAsciiWord(text.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            index = text.indexOf(word, index + 1);
        }
        return false;
    }

    private static boolean isAsciiWord(char value) {
        return (value >= 'a' && value <= 'z') || (value >= '0' && value <= '9');
    }

    private record Snapshot(List<String> loose, List<String> strict) {
    }
}
