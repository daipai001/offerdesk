package com.offerdesk.module.user.career.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 岗位方向分类规则：从 {@code resources/data/direction-rules.json} 加载。
 *
 * <p>原先是 {@code CareerMarketService.classify} 里一长串 {@code if-else}，
 * 加一个方向要往正确的位置插一段分支，插错就会抢走别的分类。现在规则变成数据：
 * <b>按 {@code priority} 升序匹配，命中第一条即停止</b>。
 *
 * <p>{@code priority} 就是原 if-else 的书写顺序，逐条一一对应，所以分类结果与改造前完全一致。
 * 调整顺序等价于调整 {@code priority}，不再需要动 Java。
 *
 * <p>文件名中的规则是「方向 + 大类 + 关键词」，大类取自 {@code family} 字段，
 * 与 {@code DIRECTION_FAMILY} / {@code career_directions.parent_code} 保持一致。
 */
public final class DirectionRuleCatalog {

    private static final String RESOURCE = "/data/direction-rules.json";

    private static final List<Rule> RULES = load();

    private DirectionRuleCatalog() {
    }

    public static List<Rule> rules() {
        return RULES;
    }

    private static List<Rule> load() {
        JsonNode root;
        try (InputStream in = DirectionRuleCatalog.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("classpath 缺少 " + RESOURCE);
            }
            root = new ObjectMapper().readTree(in);
        } catch (IOException ex) {
            throw new IllegalStateException("加载岗位方向规则失败", ex);
        }

        List<Rule> loaded = new ArrayList<>();
        for (JsonNode node : root.path("rules")) {
            String direction = node.path("direction").asText("");
            String family = node.path("family").asText("");
            int priority = node.path("priority").asInt(0);
            List<String> keywords = new ArrayList<>();
            for (JsonNode keyword : node.path("keywords")) {
                String value = keyword.asText("");
                if (!value.isEmpty()) {
                    keywords.add(value);
                }
            }
            if (direction.isEmpty() || family.isEmpty() || keywords.isEmpty()) {
                continue;
            }
            loaded.add(new Rule(priority, direction, family, List.copyOf(keywords)));
        }
        if (loaded.isEmpty()) {
            throw new IllegalStateException("岗位方向规则为空：" + RESOURCE);
        }
        loaded.sort(Comparator.comparingInt(Rule::priority));
        return List.copyOf(loaded);
    }

    /** 一条分类规则：命中任一关键词即归入 {@code direction}，其大类为 {@code family}。 */
    public record Rule(int priority, String direction, String family, List<String> keywords) {
    }
}
