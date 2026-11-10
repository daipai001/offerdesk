package com.offerdesk.module.user.job.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.offerdesk.module.user.job.support.JobFamilySupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * P0 规则解析器：只做确定性抽取，不调用外部模型。
 * 解析失败不能影响原文保存，调用方负责兜底。
 */
@Service
public class JobParseService {

    private final JobFamilySupport familySupport;

    /** 测试与纯规则调用使用无参构造；Spring 运行时注入数据库规则。 */
    public JobParseService() {
        this(null);
    }

    @Autowired
    public JobParseService(JobFamilySupport familySupport) {
        this.familySupport = familySupport;
    }

    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern FULL_DATE = Pattern.compile("(20\\d{2})[-/年](\\d{1,2})[-/月](\\d{1,2})日?");
    private static final Pattern MONTH_DAY = Pattern.compile("(\\d{1,2})月(\\d{1,2})日");
    private static final Pattern SALARY_PATTERN = Pattern.compile(
            "(\\d+(?:\\.\\d+)?\\s*[kK千]?\\s*[-~—至]\\s*\\d+(?:\\.\\d+)?\\s*[kK千万]?"
                    + "(?:\\s*[xX*·]\\s*\\d+\\s*薪)?)");
    private static final Pattern BULLET_PREFIX = Pattern.compile(
            "^[\\s\\u3000•·●○◦\\-—*]+|^\\d{1,2}[、.．)）]\\s*|^[一二三四五六七八九十]{1,2}[、.．)）]\\s*");
    private static final Pattern REQUIREMENT_HEADING = Pattern.compile(
            "^(任职要求|岗位要求|职位要求|任职资格|能力要求|我们希望你|你需要具备|要求)[:：]?.*$");
    private static final Pattern REQUIREMENT_STOP = Pattern.compile(
            "^(岗位职责|工作职责|职位描述|工作内容|福利待遇|薪资福利|加分项|关于我们|公司介绍|联系方式).*$");

    private static final List<String> CITIES = List.of(
            "北京", "上海", "广州", "深圳", "杭州", "成都", "武汉", "南京", "西安", "苏州", "重庆", "长沙",
            "厦门", "合肥", "郑州", "天津", "青岛", "大连", "珠海", "东莞", "佛山", "宁波", "无锡", "福州",
            "济南", "昆明", "南昌", "贵阳", "石家庄", "太原", "沈阳", "长春", "哈尔滨", "海口", "兰州",
            "乌鲁木齐", "呼和浩特", "银川", "西宁", "拉萨", "南宁", "惠州", "中山", "绍兴", "嘉兴", "金华",
            "台州", "常州", "南通", "徐州", "扬州", "盐城", "泰州", "镇江", "湖州", "温州", "泉州", "漳州",
            "烟台", "潍坊", "淄博", "威海", "临沂");

    private static final List<String> TECH_KEYWORDS = List.of(
            "开发", "后端", "前端", "全栈", "Java", "Go", "Python", "C++", "算法", "数据开发", "测试",
            "运维", "客户端", "Android", "iOS", "嵌入式", "安全", "架构", "服务端", "研发");
    private static final List<String> SKILL_KEYWORDS = List.of(
            "熟悉", "掌握", "精通", "了解", "具备", "技能", "工具", "框架", "语言", "Java", "Python",
            "MySQL", "SQL", "Redis", "Spring", "Excel", "Office", "设计软件", "Figma", "数据分析");
    private static final List<String> REQUIREMENT_KEYWORDS = List.of(
            "熟悉", "掌握", "精通", "了解", "具备", "能够", "经验", "本科", "硕士", "博士", "学历",
            "专业", "技能", "能力", "优先", "加分");

    /**
     * 规则解析入口：从 JD 原文抽取公司、岗位、城市、薪资、截止时间和要求项。
     * 每个字段带置信度；要求项优先取“任职要求”段落，不足 3 条时再按关键词回退。
     */
    public ParseResult parse(String rawText, String titleHint) {
        String text = rawText.replace("\r\n", "\n").replace('\r', '\n');
        List<String> lines = List.of(text.split("\n", -1));
        List<LineInfo> lineInfos = lineInfos(lines);

        List<Double> confidences = new ArrayList<>();

        Value company = firstLabeled(lines, 0.85, "公司名称", "企业名称", "单位名称", "公司", "企业", "单位");
        if (company == null) {
            company = fallbackCompany(lines, 0.6);
        }
        if (company != null) confidences.add(company.confidence());

        Value title = firstLabeled(lines, 0.85, "岗位名称", "职位名称", "招聘岗位", "招聘职位", "职位", "岗位");
        if (title == null) {
            title = fallbackTitle(lines, 0.6);
        }
        if (title == null && titleHint != null && !titleHint.isBlank()) {
            title = new Value(titleHint.trim(), 0.5);
        }
        if (title != null) confidences.add(title.confidence());

        Value city = firstLabeled(lines, 0.85, "工作地点", "工作城市", "办公地点", "城市", "地点", "base");
        if (city == null) {
            city = fallbackCity(lines, 0.55);
        }
        if (city != null) confidences.add(city.confidence());

        Value salary = firstLabeled(lines, 0.85, "薪资范围", "薪资", "薪酬", "工资", "待遇", "月薪", "年包");
        if (salary == null) {
            salary = fallbackSalary(text, 0.6);
        }
        if (salary != null) confidences.add(salary.confidence());

        Deadline deadline = extractDeadline(lines, text);
        if (deadline != null) confidences.add(deadline.confidence());

        String jobFamily = classifyJobFamily(title == null ? "" : title.value());

        List<LineInfo> explicitSection = explicitRequirementSection(lineInfos);
        List<ParsedRequirement> requirements = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (!explicitSection.isEmpty()) {
            collectRequirements(explicitSection, text, 0.9, 3, requirements, seen);
        }
        if (requirements.size() < 3) {
            List<LineInfo> fallback = new ArrayList<>();
            for (LineInfo line : lineInfos) {
                if (explicitSection.contains(line)) {
                    continue;
                }
                if (containsAny(line.text(), REQUIREMENT_KEYWORDS)) {
                    fallback.add(line);
                }
            }
            collectRequirements(fallback, text, 0.65, 1, requirements, seen);
        }
        if (requirements.size() > 30) {
            requirements = new ArrayList<>(requirements.subList(0, 30));
        }
        for (int i = 0; i < requirements.size(); i++) {
            requirements.set(i, requirements.get(i).withSort(i + 1));
            confidences.add(requirements.get(i).confidence().doubleValue());
        }

        BigDecimal avg = average(confidences);
        return new ParseResult(
                company == null ? null : truncate(company.value(), 128),
                title == null ? null : truncate(title.value(), 200),
                city == null ? null : truncate(city.value(), 64),
                salary == null ? null : truncate(salary.value(), 64),
                deadline == null ? null : deadline.value(),
                jobFamily,
                avg,
                requirements);
    }

    /**
     * 人工新增要求项时复用同一套分类规则。
     */
    public String classifyRequirement(String content) {
        String text = content == null ? "" : content;
        if (containsAny(text, List.of("本科", "硕士", "博士", "学历", "专业", "985", "211", "统招"))) {
            return "EDUCATION";
        }
        if (containsAny(text, List.of("经验", "实习", "工作年限", "年以上", "应届"))) {
            return "EXPERIENCE";
        }
        if (containsAny(text, SKILL_KEYWORDS)) {
            return "SKILL";
        }
        return "OTHER";
    }

    /**
     * 按岗位名称判断岗位族：DATA / TECH / PRODUCT / DESIGN / OPERATION / SALES / OTHER。
     */
    public String classifyJobFamily(String title) {
        String text = title == null ? "" : title;
        if (familySupport != null) {
            String resolved = familySupport.resolve(text);
            if (resolved != null) {
                return resolved;
            }
        }
        if (containsAny(text, List.of("数据分析", "数据科学", "商业分析", "BI"))) {
            return "DATA";
        }
        if (containsAny(text, List.of("算法"))) {
            return "TECH";
        }
        if (containsAny(text, List.of("产品"))) {
            return "PRODUCT";
        }
        if (containsAny(text, List.of("设计", "UI", "UX", "交互", "视觉"))) {
            return "DESIGN";
        }
        if (containsAny(text, List.of("运营", "增长", "内容"))) {
            return "OPERATION";
        }
        if (containsAny(text, List.of("销售", "市场", "商务", "客户"))) {
            return "SALES";
        }
        if (containsAny(text, TECH_KEYWORDS)) {
            return "TECH";
        }
        return "OTHER";
    }

    /**
     * 要求项权重：包含“精通/必须/至少”等强要求时记 3，否则记 1。
     */
    public int weightOf(String content) {
        return weightOf(content, 1);
    }

    /**
     * 解析“任职要求”段落时使用 defaultWeight=3（必须项）；
     * 命中“优先 / 加分 / 更佳”则降为 1（加分项）。
     */
    private int weightOf(String content, int defaultWeight) {
        String text = content == null ? "" : content;
        if (containsAny(text, List.of("优先", "加分", "更佳", "最好"))) {
            return 1;
        }
        return containsAny(text, List.of("精通", "必须", "至少", "熟练", "核心", "要求"))
                ? 3 : defaultWeight;
    }

    private void collectRequirements(List<LineInfo> candidates, String fullText, double confidence,
            int defaultWeight, List<ParsedRequirement> output, Set<String> seen) {
        for (LineInfo line : candidates) {
            String cleaned = cleanLine(line.text());
            if (cleaned.isBlank() || cleaned.length() < 4 || cleaned.length() > 200) {
                continue;
            }
            if (REQUIREMENT_HEADING.matcher(cleaned).matches() || REQUIREMENT_STOP.matcher(cleaned).matches()) {
                continue;
            }
            for (String part : expandParts(cleaned)) {
                String content = part.trim();
                if (content.length() < 4 || content.length() > 200) {
                    continue;
                }
                String key = content.toLowerCase(Locale.ROOT);
                if (!seen.add(key)) {
                    continue;
                }
                int start = fullText.indexOf(content);
                Integer sourceStart = start >= 0 ? start : null;
                Integer sourceEnd = start >= 0 ? start + content.length() : null;
                BigDecimal itemConfidence = BigDecimal.valueOf(confidence).setScale(4, RoundingMode.HALF_UP);
                output.add(new ParsedRequirement(content, classifyRequirement(content),
                        weightOf(content, defaultWeight), itemConfidence, sourceStart, sourceEnd,
                        output.size() + 1));
            }
        }
    }

    private List<String> expandParts(String line) {
        List<String> parts = new ArrayList<>();
        String[] split = line.split("[；;]", -1);
        if (split.length <= 1) {
            parts.add(line);
            return parts;
        }
        for (String part : split) {
            String cleaned = cleanLine(part);
            if (!cleaned.isBlank()) {
                parts.add(cleaned);
            }
        }
        return parts.isEmpty() ? List.of(line) : parts;
    }

    private List<LineInfo> explicitRequirementSection(List<LineInfo> lines) {
        int start = -1;
        int end = lines.size();
        for (int i = 0; i < lines.size(); i++) {
            String text = lines.get(i).text().trim();
            if (start < 0 && REQUIREMENT_HEADING.matcher(text).matches()) {
                start = i + 1;
                continue;
            }
            if (start >= 0 && i >= start && REQUIREMENT_STOP.matcher(text).matches()) {
                end = i;
                break;
            }
        }
        if (start < 0) {
            return List.of();
        }
        return lines.subList(Math.min(start, lines.size()), Math.min(end, lines.size()));
    }

    private List<LineInfo> lineInfos(List<String> lines) {
        List<LineInfo> result = new ArrayList<>();
        StringBuilder buffer = null;
        int startOffset = 0;
        int offset = 0;
        for (String raw : lines) {
            int lineStart = offset;
            offset += raw.length() + 1;
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (buffer == null) {
                buffer = new StringBuilder(line);
                startOffset = lineStart;
                continue;
            }
            if (shouldMerge(buffer.toString(), line)) {
                buffer.append(joinContinuation(buffer.toString(), line));
            } else {
                result.add(new LineInfo(buffer.toString(), startOffset));
                buffer = new StringBuilder(line);
                startOffset = lineStart;
            }
        }
        if (buffer != null && buffer.length() > 0) {
            result.add(new LineInfo(buffer.toString(), startOffset));
        }
        return result;
    }

    /**
     * 截图/PDF 的 JD 经常在括号、斜杠、顿号处断行。
     * 先把这类断行拼回一条完整要求，避免一条要求被拆成「…（Java/」和「JavaScript）…」两条。
     */
    private boolean shouldMerge(String previous, String next) {
        if (previous.isBlank() || next.isBlank()) {
            return false;
        }
        if (bracketBalance(previous) > 0) {
            return true;
        }
        char last = previous.charAt(previous.length() - 1);
        if ("/、，,（(【[".indexOf(last) >= 0) {
            return true;
        }
        if (previous.endsWith("以及") || previous.endsWith("或") || previous.endsWith("和")
                || previous.endsWith("及") || previous.endsWith("与")) {
            return true;
        }
        char first = next.charAt(0);
        return "）)】]".indexOf(first) >= 0;
    }

    private int bracketBalance(String text) {
        int balance = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '（' || ch == '(' || ch == '【' || ch == '[') {
                balance++;
            } else if (ch == '）' || ch == ')' || ch == '】' || ch == ']') {
                balance = Math.max(0, balance - 1);
            }
        }
        return balance;
    }

    private String joinContinuation(String previous, String next) {
        if (previous.isEmpty()) {
            return next;
        }
        char last = previous.charAt(previous.length() - 1);
        char first = next.charAt(0);
        if (isAsciiWord(last) && isAsciiWord(first)) {
            return " " + next;
        }
        return next;
    }

    private boolean isAsciiWord(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9');
    }

    private Value firstLabeled(List<String> lines, double confidence, String... labels) {
        for (String label : labels) {
            for (String raw : lines) {
                String line = raw.trim();
                int index = line.indexOf(label);
                if (index < 0) {
                    continue;
                }
                if (label.equals("岗位") && (line.contains("职责") || line.contains("描述")
                        || line.contains("要求"))) {
                    continue;
                }
                if (label.equals("公司") && (line.contains("介绍") || line.contains("简介"))) {
                    continue;
                }
                String value = line.substring(index + label.length());
                value = value.replaceFirst("^\\s*[:：]\\s*", "").trim();
                if (value.isBlank() || value.startsWith("详情") || value.startsWith("位于")
                        || value.startsWith("描述")) {
                    continue;
                }
                return new Value(value, confidence);
            }
        }
        return null;
    }

    private Value fallbackCompany(List<String> lines, double confidence) {
        Pattern pattern = Pattern.compile(".*(?:有限公司|有限责任公司|集团|股份|科技|银行|研究院|事务所).*");
        for (int i = 0; i < Math.min(lines.size(), 12); i++) {
            String line = lines.get(i).trim();
            if (line.isBlank() || line.length() > 60 || line.contains("招聘") || line.contains("岗位")) {
                continue;
            }
            String candidate = line.replaceFirst("[·•]\\s*(HRBP|HR|招聘者|招聘|猎头).*$", "").trim();
            if (pattern.matcher(candidate).matches()) {
                return new Value(candidate, confidence);
            }
        }
        return null;
    }

    private Value fallbackTitle(List<String> lines, double confidence) {
        List<String> keywords = List.of("工程师", "开发", "产品经理", "设计师", "运营", "分析师", "实习生",
                "管培生", "经理", "专员", "顾问", "研究员", "架构师", "测试", "运维");
        for (int i = 0; i < Math.min(lines.size(), 20); i++) {
            String line = lines.get(i).trim();
            if (line.isBlank() || line.length() > 100) {
                continue;
            }
            if (line.contains("职位详情") || line.contains("新发布") || line.contains("HRBP")
                    || line.contains("今日回复")) {
                continue;
            }
            if (containsAny(line, keywords)) {
                String title = line.replaceFirst(
                        "\\s+\\d+(?:\\.\\d+)?\\s*[-~—至]\\s*\\d+(?:\\.\\d+)?\\s*[kK千万]?.*$", "").trim();
                return new Value(title.isEmpty() ? line : title, confidence);
            }
        }
        return null;
    }

    private Value fallbackCity(List<String> lines, double confidence) {
        for (int i = 0; i < Math.min(lines.size(), 15); i++) {
            String line = lines.get(i);
            for (String city : CITIES) {
                if (line.contains(city)) {
                    return new Value(city, confidence);
                }
            }
        }
        return null;
    }

    private Value fallbackSalary(String text, double confidence) {
        if (text.contains("面议")) {
            return new Value("面议", 0.7);
        }
        Matcher matcher = SALARY_PATTERN.matcher(text);
        while (matcher.find()) {
            String candidate = normalizeSalary(matcher.group(1));
            if (candidate.matches(".*[kK千万].*")) {
                return new Value(candidate, confidence);
            }
        }
        return null;
    }

    private Deadline extractDeadline(List<String> lines, String text) {
        Value labeled = firstLabeled(lines, 0.85, "投递截止", "报名截止", "截止日期", "截止时间", "截止");
        String source = labeled == null ? text : labeled.value();
        LocalDate date = parseDate(source);
        if (date == null && labeled == null) {
            return null;
        }
        if (date == null) {
            return null;
        }
        LocalDateTime endOfDay = date.atTime(23, 59, 59);
        LocalDateTime utc = endOfDay.atZone(USER_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        return new Deadline(utc, labeled == null ? 0.55 : labeled.confidence());
    }

    private LocalDate parseDate(String text) {
        Matcher full = FULL_DATE.matcher(text);
        if (full.find()) {
            return LocalDate.of(Integer.parseInt(full.group(1)), Integer.parseInt(full.group(2)),
                    Integer.parseInt(full.group(3)));
        }
        Matcher shortDate = MONTH_DAY.matcher(text);
        if (shortDate.find()) {
            LocalDate today = LocalDate.now(USER_ZONE);
            LocalDate date = LocalDate.of(today.getYear(), Integer.parseInt(shortDate.group(1)),
                    Integer.parseInt(shortDate.group(2)));
            if (date.isBefore(today.minusDays(1))) {
                date = date.plusYears(1);
            }
            return date;
        }
        return null;
    }

    private String normalizeSalary(String value) {
        return value.replaceAll("\\s+", "")
                .replace('—', '-')
                .replace('~', '-')
                .replace('至', '-');
    }

    private String cleanLine(String line) {
        return BULLET_PREFIX.matcher(line.trim()).replaceFirst("").trim();
    }

    private boolean containsAny(String text, List<String> keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private BigDecimal average(List<Double> values) {
        if (values.isEmpty()) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        double sum = values.stream().mapToDouble(Double::doubleValue).sum();
        return BigDecimal.valueOf(sum / values.size()).setScale(4, RoundingMode.HALF_UP);
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record LineInfo(String text, int offset) {
    }

    private record Value(String value, double confidence) {
    }

    private record Deadline(LocalDateTime value, double confidence) {
    }

    public record ParsedRequirement(String content, String reqType, int weight, BigDecimal confidence,
            Integer sourceStart, Integer sourceEnd, int sortNo) {

        public ParsedRequirement withSort(int sortNo) {
            return new ParsedRequirement(content, reqType, weight, confidence, sourceStart, sourceEnd, sortNo);
        }
    }

    public record ParseResult(String company, String title, String city, String salaryRange,
            LocalDateTime deadline, String jobFamily, BigDecimal avgConfidence,
            List<ParsedRequirement> requirements) {
    }
}
