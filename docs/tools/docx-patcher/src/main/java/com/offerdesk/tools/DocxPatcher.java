package com.offerdesk.tools;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;

/**
 * Word 交付物的定点修订工具（Apache POI）。
 *
 * <p>用法（最后一个参数是日志文件，避免控制台中文乱码）：
 * <pre>
 *   inspect &lt;docx&gt; &lt;keyword|起止段号&gt; &lt;log.txt&gt;
 *   table   &lt;docx&gt; &lt;表序号&gt; &lt;起始行&gt; &lt;结束行&gt; &lt;log.txt&gt;
 *   fix-api &lt;in.docx&gt; &lt;out.docx&gt;
 *   fix-db  &lt;in.docx&gt; &lt;out.docx&gt;
 *   fix-prd &lt;in.docx&gt; &lt;out.docx&gt;
 *   replace &lt;in.docx&gt; &lt;out.docx&gt; &lt;旧文本&gt; &lt;新文本&gt;
 *   rebuild-manual &lt;内容源.txt&gt; &lt;旧手册.docx&gt; &lt;图片目录&gt; &lt;out.docx&gt; &lt;log.txt&gt;
 *   rebuild-admin  &lt;内容源.txt&gt; &lt;旧手册.docx&gt; &lt;图片目录&gt; &lt;out.docx&gt; &lt;log.txt&gt;
 *   new-api-doc    &lt;契约.json&gt; &lt;模板.docx&gt; &lt;out.docx&gt; &lt;log.txt&gt;
 * </pre>
 *
 * <p>只做「定位 + 替换 + 追加 + 前置重建」几类操作，不重建文档，尽量保留原有样式。
 */
public final class DocxPatcher {

    /** OOXML 主命名空间。 */
    private static final String W_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    /** 关系命名空间（图片 r:embed 用）。 */
    private static final String R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private static PrintStream log = System.out;

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("usage: inspect|table|fix-api|fix-db|fix-prd ...");
            return;
        }
        String command = args[0];
        String lastArg = args[args.length - 1];
        if (lastArg.toLowerCase(Locale.ROOT).endsWith(".txt")) {
            log = new PrintStream(Files.newOutputStream(Path.of(lastArg)), true, StandardCharsets.UTF_8);
        }
        switch (command) {
            case "inspect" -> inspect(Path.of(args[1]), args[2]);
            case "table" -> table(Path.of(args[1]), Integer.parseInt(args[2]),
                    Integer.parseInt(args[3]), Integer.parseInt(args[4]));
            case "info" -> info(Path.of(args[1]));
            case "images" -> images(Path.of(args[1]));
            case "merge" -> merge(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]),
                    args.length > 4 ? args[4] : "第二部分 · 运营管理后台操作手册");
            case "fix-manual" -> fixManual(Path.of(args[1]), Path.of(args[2]));
            case "fix-api" -> fixApi(Path.of(args[1]), Path.of(args[2]));
            case "fix-db" -> fixDb(Path.of(args[1]), Path.of(args[2]));
            case "fix-prd" -> fixPrd(Path.of(args[1]), Path.of(args[2]));
            case "replace" -> replaceDoc(Path.of(args[1]), Path.of(args[2]), args[3], args[4]);
            case "rebuild-manual" -> rebuildManual(Path.of(args[1]), Path.of(args[2]),
                    Path.of(args[3]), Path.of(args[4]));
            case "rebuild-admin" -> rebuildAdmin(Path.of(args[1]), Path.of(args[2]),
                    Path.of(args[3]), Path.of(args[4]));
            case "new-api-doc" -> generateApiDoc(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]));
            default -> log.println("unknown command: " + command);
        }
        log.flush();
    }

    // ------------------------------------------------------------ 结构与合并

    /** 打印文档规模、样式、编号与图片情况，用于判断能否安全合并。 */
    private static void info(Path docx) throws IOException {
        try (XWPFDocument doc = open(docx)) {
            List<org.w3c.dom.Element> paragraphs = domParagraphs(doc);
            int tables = doc.getTables().size();
            int drawings = domDescendants(doc.getDocument().getDomNode(), "drawing").size();
            List<org.w3c.dom.Element> blips = domDescendants(doc.getDocument().getDomNode(), "blip");
            log.printf("paragraphs=%d tables=%d drawings=%d blips=%d%n",
                    paragraphs.size(), tables, drawings, blips.size());
            // 样式使用情况
            java.util.Map<String, Integer> styles = new java.util.TreeMap<>();
            for (XWPFParagraph paragraph : doc.getParagraphs()) {
                String style = paragraph.getStyle();
                styles.merge(style == null ? "(none)" : style, 1, Integer::sum);
            }
            log.println("styles(段落): " + styles);
            // 编号（列表圆点）使用情况
            int numPr = domDescendants(doc.getDocument().getDomNode(), "numPr").size();
            log.println("numPr(列表编号)=" + numPr);
            // 图片关系
            for (org.apache.poi.openxml4j.opc.PackageRelationship rel : doc.getPackage().getRelationships()) {
                String type = rel.getRelationshipType();
                if (type != null && type.endsWith("image")) {
                    log.printf("image rel %s -> %s%n", rel.getId(), rel.getTargetURI());
                }
            }
        }
    }

    /**
     * 按文档顺序列出每个段落：样式、文字、图片关系号与显示尺寸。
     * 同时扫描表格单元格（小程序部分是左图右文的表格布局）。
     * 用来规划「把旧原型截图换成实机截图」，需要知道每张图落在哪一段、多大。
     */
    private static void images(Path docx) throws IOException {
        try (XWPFDocument doc = open(docx)) {
            int[] figure = {0};
            int paragraphIndex = 0;
            List<XWPFTable> tables = doc.getTables();
            int tableIndex = 0;
            int[] lastTable = {-1};
            for (org.apache.poi.xwpf.usermodel.IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    logParagraph(paragraph, "P[" + paragraphIndex + "]", figure, lastTable);
                    paragraphIndex++;
                } else if (element instanceof XWPFTable table) {
                    List<XWPFTableRow> rows = table.getRows();
                    for (int r = 0; r < rows.size(); r++) {
                        List<XWPFTableCell> cells = rows.get(r).getTableCells();
                        for (int c = 0; c < cells.size(); c++) {
                            List<XWPFParagraph> inner = cells.get(c).getParagraphs();
                            for (int p = 0; p < inner.size(); p++) {
                                String where = String.format("T[%d/%d]R[%d]C[%d]P[%d]",
                                        tableIndex, tables.size(), r, c, p);
                                logParagraph(inner.get(p), where, figure, lastTable);
                            }
                        }
                    }
                    lastTable[0] = tableIndex;
                    tableIndex++;
                }
            }
            log.println("图片总数=" + figure[0]);
        }
    }

    /** 打印一个段落：图片标记 + 文本。lastTable 用于记录当前所属表，便于分组查看。 */
    private static void logParagraph(XWPFParagraph paragraph, String where, int[] figure, int[] lastTable) {
        List<org.w3c.dom.Element> blips = domDescendants(paragraph.getCTP().getDomNode(), "blip");
        List<org.w3c.dom.Element> extents = domDescendants(paragraph.getCTP().getDomNode(), "extent");
        StringBuilder mark = new StringBuilder();
        for (org.w3c.dom.Element blip : blips) {
            String embed = blip.getAttributeNS(R_NS, "embed");
            if (embed == null || embed.isEmpty()) {
                embed = blip.getAttribute("r:embed");
            }
            figure[0]++;
            mark.append(" <#").append(figure[0]).append(' ').append(embed).append('>');
        }
        for (org.w3c.dom.Element extent : extents) {
            // EMU 转像素：914400 EMU = 1 英寸 = 96 像素
            long cx = Long.parseLong(extent.getAttribute("cx"));
            long cy = Long.parseLong(extent.getAttribute("cy"));
            mark.append(" [").append(Math.round(cx / 9525.0)).append('x')
                    .append(Math.round(cy / 9525.0)).append("px]");
        }
        String text = safeText(paragraph);
        if (mark.length() == 0 && text.isBlank()) {
            return;
        }
        String style = paragraph.getStyle() == null ? "-" : paragraph.getStyle();
        log.printf("%s %s%s %s%n", where, style, mark, trim(text));
    }

    /**
     * 把 appendix 文档的正文追加到 main 文档末尾，输出合并结果。
     * 图片会重新导入并改写 r:embed，避免跨文档引用失效。
     */
    private static void merge(Path mainPath, Path appendixPath, Path out, String partTitle)
            throws IOException, org.apache.poi.openxml4j.exceptions.InvalidFormatException {
        try (XWPFDocument main = open(mainPath); XWPFDocument appendix = open(appendixPath)) {
            // 1) 建立 appendix 的图片关系映射：rId -> 图片字节
            // 注意：图片关系挂在 document part 上，不是 package 根上。
            java.util.Map<String, byte[]> imageData = new java.util.LinkedHashMap<>();
            java.util.Map<String, Integer> imageFormat = new java.util.LinkedHashMap<>();
            for (org.apache.poi.openxml4j.opc.PackageRelationship rel
                    : appendix.getPackagePart().getRelationships()) {
                String type = rel.getRelationshipType();
                if (type == null || !type.endsWith("image")) {
                    continue;
                }
                org.apache.poi.openxml4j.opc.PackagePart part;
                try {
                    part = appendix.getPackagePart().getRelatedPart(rel);
                } catch (org.apache.poi.openxml4j.exceptions.InvalidFormatException ex) {
                    log.println("skip image rel " + rel.getId() + ": " + ex.getMessage());
                    continue;
                }
                if (part == null) {
                    continue;
                }
                try (InputStream input = part.getInputStream()) {
                    byte[] bytes = input.readAllBytes();
                    imageData.put(rel.getId(), bytes);
                    imageFormat.put(rel.getId(), pictureFormat(part.getPartName().getName()));
                }
            }
            log.println("appendix 图片关系数=" + imageData.size());
            // 2) 逐个体元素深拷贝并按需改写图片 rId（见下方循环）
            java.util.Map<String, String> remapped = new java.util.HashMap<>();
            // 0) 先插入分页符 + 第二部分标题与说明，随后追加后台手册正文
            XWPFParagraph pageBreak = main.createParagraph();
            pageBreak.createRun().addBreak(org.apache.poi.xwpf.usermodel.BreakType.PAGE);
            XWPFParagraph partHeading = main.createParagraph();
            partHeading.setStyle("Heading1");
            partHeading.createRun().setText(partTitle);
            XWPFParagraph partNote = main.createParagraph();
            partNote.createRun().setText("以下内容合并自《OfferDesk-后台操作手册 v1.0》，描述仓库中的运营管理端原型"
                    + "（docs/prototype/admin.html，桌面端 1440×900）：管理端 API 与页面尚未落地，数据为浏览器本地 mock，"
                    + "所有操作只写入当前浏览器的 localStorage。");

            int copied = 0;
            int images = 0;
            // 逐个体元素深拷贝：xmlbeans 不支持跨文档 DOM 拷贝，用 CTP/CTTbl 的 set() 做深拷贝。
            for (org.apache.poi.xwpf.usermodel.IBodyElement element : appendix.getBodyElements()) {
                if (element instanceof XWPFParagraph source) {
                    XWPFParagraph target = main.createParagraph();
                    target.getCTP().set(source.getCTP());
                    images += remapImages(target.getCTP().getDomNode(), imageData, imageFormat, remapped, main, log);
                    copied++;
                } else if (element instanceof XWPFTable sourceTable) {
                    XWPFTable target = main.createTable();
                    target.getCTTbl().set(sourceTable.getCTTbl());
                    images += remapImages(target.getCTTbl().getDomNode(), imageData, imageFormat, remapped, main, log);
                    copied++;
                }
            }
            save(main, out);
            log.printf("merged: %d 个顶层元素，重导入图片 %d 张%n", copied, images);
        }
    }

    /**
     * 把一段 XML 里的图片引用改写到目标文档：图片数据重新导入，r:embed 换成新的 rId。
     * 同一张图只导入一次（remapped 缓存）。
     */
    private static int remapImages(org.w3c.dom.Node root, java.util.Map<String, byte[]> imageData,
            java.util.Map<String, Integer> imageFormat, java.util.Map<String, String> remapped,
            XWPFDocument target, PrintStream logger) {
        int imported = 0;
        for (org.w3c.dom.Element blip : domDescendants(root, "blip")) {
            String old = blip.getAttributeNS(R_NS, "embed");
            if (old == null || old.isEmpty()) {
                old = blip.getAttribute("r:embed");
            }
            if (old == null || old.isEmpty()) {
                continue;
            }
            String fresh = remapped.get(old);
            if (fresh == null) {
                byte[] bytes = imageData.get(old);
                if (bytes != null) {
                    try {
                        fresh = target.addPictureData(new java.io.ByteArrayInputStream(bytes),
                                imageFormat.get(old));
                        remapped.put(old, fresh);
                        imported++;
                    } catch (org.apache.poi.openxml4j.exceptions.InvalidFormatException ex) {
                        logger.println("add picture failed " + old + ": " + ex.getMessage());
                    }
                }
            }
            if (fresh != null) {
                blip.setAttributeNS(R_NS, "r:embed", fresh);
            }
        }
        return imported;
    }

    /** 根据部件扩展名判断 POI 的图片类型常量。 */
    private static int pictureFormat(String partName) {
        String lower = partName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return org.apache.poi.xwpf.usermodel.Document.PICTURE_TYPE_PNG;
        }
        if (lower.endsWith(".gif")) {
            return org.apache.poi.xwpf.usermodel.Document.PICTURE_TYPE_GIF;
        }
        if (lower.endsWith(".bmp")) {
            return org.apache.poi.xwpf.usermodel.Document.PICTURE_TYPE_BMP;
        }
        if (lower.endsWith(".tif") || lower.endsWith(".tiff")) {
            return org.apache.poi.xwpf.usermodel.Document.PICTURE_TYPE_TIFF;
        }
        return org.apache.poi.xwpf.usermodel.Document.PICTURE_TYPE_JPEG;
    }

    // ------------------------------------------------------------ 定位（只读）

    /** keyword 支持纯文本匹配或 "起始段-结束段" 段号范围。 */
    private static void inspect(Path docx, String keyword) throws IOException {
        try (XWPFDocument doc = open(docx)) {
            List<XWPFParagraph> paragraphs = doc.getParagraphs();
            if (keyword.matches("\\d+-\\d+")) {
                String[] parts = keyword.split("-");
                int from = Integer.parseInt(parts[0]);
                int to = Integer.parseInt(parts[1]);
                for (int i = Math.max(0, from); i < Math.min(paragraphs.size(), to + 1); i++) {
                    XWPFParagraph paragraph = paragraphs.get(i);
                    log.printf("P[%d] style=%s text=%s%n", i, paragraph.getStyle(), trim(paragraph.getText()));
                }
                return;
            }
            String needle = keyword.toLowerCase(Locale.ROOT);
            for (int i = 0; i < paragraphs.size(); i++) {
                XWPFParagraph paragraph = paragraphs.get(i);
                String text = paragraph.getText();
                if (text.toLowerCase(Locale.ROOT).contains(needle)) {
                    log.printf("P[%d] style=%s text=%s%n", i, paragraph.getStyle(), trim(text));
                }
            }
            List<XWPFTable> tables = doc.getTables();
            for (int t = 0; t < tables.size(); t++) {
                List<XWPFTableRow> rows = tables.get(t).getRows();
                for (int r = 0; r < rows.size(); r++) {
                    List<XWPFTableCell> cells = rows.get(r).getTableCells();
                    for (int c = 0; c < cells.size(); c++) {
                        String text = cellText(cells.get(c));
                        if (text.toLowerCase(Locale.ROOT).contains(needle)) {
                            log.printf("T[%d] R[%d] C[%d] text=%s%n", t, r, c, trim(text));
                        }
                    }
                }
            }
        }
    }

    private static void table(Path docx, int tableIndex, int fromRow, int toRow) throws IOException {
        try (XWPFDocument doc = open(docx)) {
            List<XWPFTable> tables = doc.getTables();
            if (tableIndex < 0 || tableIndex >= tables.size()) {
                log.println("table index out of range, total=" + tables.size());
                return;
            }
            List<XWPFTableRow> rows = tables.get(tableIndex).getRows();
            log.printf("table %d rows=%d%n", tableIndex, rows.size());
            for (int r = Math.max(0, fromRow); r < Math.min(rows.size(), toRow + 1); r++) {
                List<XWPFTableCell> cells = rows.get(r).getTableCells();
                StringBuilder builder = new StringBuilder();
                for (int c = 0; c < cells.size(); c++) {
                    builder.append("| C").append(c).append('=').append(trim(cellText(cells.get(c)))).append(' ');
                }
                log.printf("R[%d]%s%n", r, builder);
            }
        }
    }

    // ---------------------------------------------------------------- 操作手册

    /**
     * 更新合并后的操作手册：封面、模块索引、岗位决策、简历与注销口径。
     * 文案以当前实现为准（岗位三态、最多 3 份简历、注销立即删除）。
     */
    private static void fixManual(Path in, Path out) throws IOException {
        try (XWPFDocument doc = open(in)) {
            List<String> result = new ArrayList<>();
            // 封面与使用说明（先按整段替换，避免误伤其他句子）
            result.add("封面 kicker: " + replaceAll(doc, "OFFERDESK · PROTOTYPE MANUAL", "OFFERDESK · OPERATIONS MANUAL"));
            result.add("封面副标题: " + replaceExact(doc, "可操作原型", "小程序 + 运营后台"));
            result.add("封面说明: " + replaceAll(doc,
                    "逐按钮说明 · 36 个真实界面状态 · 截图均来自当前原型",
                    "小程序逐按钮说明 + 运营后台 8 个模块 · 截图来自原型 · 文案已按当前实现更新（岗位三态 / 多简历 / 立即注销）"));
            result.add("使用说明: " + replaceParagraphContaining(doc, "本手册描述的是手机界面内的",
                    "本手册描述小程序与运营后台的操作流程：小程序部分对应仓库中的可操作原型（docs/prototype/app.html），"
                            + "后台部分对应运营后台原型（docs/prototype/admin.html）。两者都不连接后端，数据保存在当前浏览器本地，"
                            + "适合确认交互、文案与状态流转；与当前实现有差异的地方已在本版更新。"));
            result.add("打开方式: " + replaceParagraphContaining(doc, "会直接进入 app.html",
                    "双击 docs/prototype/index.html 会直接进入小程序原型（app.html）；运营后台原型是 docs/prototype/admin.html。"));
            result.add("适用文件表: " + setCellByRowContains(doc, 0, "docs/prototype/index.html", 1,
                    "docs/prototype/index.html（小程序原型入口）、docs/prototype/admin.html（运营后台原型入口）"));
            result.add("数据表行: " + setCellByRowContains(doc, 0, "数据保存在浏览器", 1,
                    "可操作原型 v2.1 · 数据保存在浏览器 localStorage"));
            // 模块索引
            result.add("索引条目: " + replaceAll(doc,
                    "订阅开关、导出 JSON/CSV、冷静期与撤销",
                    "订阅开关、导出 JSON/CSV、注销（立即删除）"));
            // 岗位决策
            result.add("放弃提示: " + replaceAll(doc,
                    "原型暂用暂存页承载放弃结果；真实产品可在岗位库中单独筛选已放弃。",
                    "放弃后可在岗位库的「放弃岗」筛选里查看；岗位归属只有暂存岗、已投岗、放弃岗三种，新建岗位默认就是暂存岗。"));
            result.add("报告弹层说明: " + replaceAll(doc,
                    "现在投进入记录投递；先暂存把岗位标记为 STASHED 并跳到暂存页；放弃会打开原因选择；返回只关闭弹层。",
                    "现在投进入记录投递；先暂存把岗位标记为 STASHED 并跳到暂存页"
                            + "（已经是暂存岗时，按钮显示为「已在暂存岗」且不可重复点击）；放弃会打开原因选择；返回只关闭弹层。"));
            // 简历与能力库
            result.add("导入确认说明: " + replaceAll(doc,
                    "保存简历与识别出的项目/技能证据，生成「通用版 · 本次导入」，并把这些证据写入能力库，然后回到今天。",
                    "把识别到的项目、实习、技能、奖项四类证据写入当前简历，并自动生成一个新的版本快照（v1、v2…），然后回到今天。"));
            result.add("能力库补充: " + appendParagraphToCell(doc, "证据点来自简历文本里的项目",
                    "能力库支持最多 3 份简历：点顶部简历名切换当前简历，点当前那份可以重命名或删除；"
                            + "至少要保留一份，删除时该简历的条目会一起删除。"));
            result.add("解析方式补充: " + appendParagraphToCell(doc, "证据点来自简历文本里的项目",
                    "解析优先走 AI，按项目 / 实习 / 技能 / 奖项四类归类，一段经历只出一条；"
                            + "AI 不可用时自动回退规则解析，导入不会中断。"));
            result.add("解析授权口径: " + replaceAll(doc,
                    "解析优先走 AI，按项目 / 实习 / 技能 / 奖项四类归类，一段经历只出一条；AI 不可用时自动回退规则解析，导入不会中断。",
                    "已授权外部 AI 且服务可用时优先走 AI，按项目 / 实习 / 技能 / 奖项四类归类；"
                            + "未授权或 AI 不可用时直接走本地规则解析，导入不会中断。"));
            // 注销：改为立即删除
            result.add("注销按钮: " + replaceAll(doc, "「开始 7 天注销倒计时」", "「注销并删除数据」"));
            result.add("注销流程: " + replaceAll(doc,
                    "开始注销后账号标记为待注销并进入冷静期页；原型不会真的清理本机数据。",
                    "提交后需再次输入「确认注销」，确认即物理删除账号与全部业务数据，不保留冷静期、无法撤销；"
                            + "只有脱敏工单和导出记录会保留。"));
            result.add("注销提示: " + replaceAll(doc,
                    "提示：注销与导出是两件独立的事，建议先导出再注销。",
                    "提示：注销与导出是两件独立的事，建议先导出再注销；注销是终态操作，没有恢复入口。"));
            result.add("注销小节标题: " + replaceAll(doc, "注销冷静期", "注销结果"));
            result.add("注销小节操作: " + replaceAll(doc, "点击：「导出」；「撤销」。", "点击：「返回设置」。"));
            result.add("注销图注: " + replaceAll(doc, "图 36 · 账号待注销", "图 36 · 注销完成"));
            result.add("删除说明演示: " + replaceAll(doc,
                    "原型中的账号与删除流程只做状态演示。",
                    "小程序端的注销为立即删除账号与业务数据；后台原型中的工单只做状态演示。"));
            result.add("工单列表列名: " + replaceAll(doc,
                    "用户、状态、申请时间、冷静期结束时间和原因",
                    "用户、状态、申请时间、清理时间和原因"));
            result.add("工单操作列: " + replaceAll(doc,
                    "冷静期中的工单「到期清理」；分页。", "工单状态与「清理」；分页。"));
            result.add("注销后说明: " + replaceAll(doc,
                    "冷静期内仍可导出数据；撤销会恢复账号为正常状态并回到我的。",
                    "注销后无法再用该账号登录；如需留档，请在注销前导出数据。"));
            result.add("注销页提示: " + replaceAll(doc,
                    "提示：页面展示预计注销时间，原型只在本地记录状态。",
                    "提示：注销立即生效且不可撤销，提交前请确认已导出需要保留的数据。"));
            result.add("验收路径: " + replaceAll(doc, "最后测试导出和注销结果。", "最后测试导出与注销（立即删除）。"));
            // 后台部分：删除口径
            result.add("后台删除边界: " + replaceExact(doc, "删除有冷静期", "删除即清理"));
            result.add("后台删除说明: " + replaceAll(doc,
                    "删除工单必须等 7 天冷静期结束才能清理；冷静期内用户可撤销，管理员不能提前清理。",
                    "用户提交注销即立即删除账号与业务数据，管理端不再需要等待冷静期；删除工单只保留脱敏记录用于审计。"));
            result.add("后台用户管理说明: " + replaceAll(doc,
                    "「删除」创建 7 天冷静期删除工单。待删除和已删除账号不再显示删除入口。",
                    "「删除」创建删除工单，提交后立即物理删除业务数据。已删除账号不再显示删除入口。"));
            result.add("后台工单说明: " + replaceAll(doc,
                    "删除必须等 7 天冷静期结束，且管理员不能查看全文。",
                    "删除在用户提交注销时即完成，管理员不展示用户材料全文。"));
            result.add("后台工单图注: " + replaceAll(doc, "图 17 · 删除工单与冷静期", "图 17 · 删除工单与清理状态"));
            result.add("后台工单列表: " + replaceAll(doc,
                    "冷静期未结束时点「到期清理」会被拒绝并提示不能提前清理；到期后才允许加入清理队列。",
                    "注销已即时完成，工单只保留脱敏记录与清理状态，供审计追溯。"));
            result.add("后台工单抽屉: " + replaceAll(doc, "申请时间和冷静期结束时间", "申请时间和清理时间"));
            result.add("后台工单提示: " + replaceAll(doc,
                    "提示：示例 d_301 尚未到期，点击会被拒绝；这是双重冷静期校验的一部分。",
                    "提示：工单不再有冷静期，展示的是脱敏后的清理结果。"));
            result.add("后台字典清理: " + replaceAll(doc,
                    "导出工单重试/交付、删除工单冷静期/清理", "导出工单重试/交付、删除工单清理"));
            result.add("后台字典行: " + replaceExact(doc, "冷静期", "清理方式"));
            result.add("后台字典说明: " + replaceAll(doc,
                    "删除有 7 天冷静期，冷静期内用户可撤销；未到期点「到期清理」会被拒绝。",
                    "注销即立即删除账号与业务数据，工单只保留脱敏记录用于审计。"));
            result.add("本版新增操作: " + appendManualAppendix(doc));
            save(doc, out);
            result.forEach(log::println);
        }
    }

    /** 在手册末尾追加 v1.2 新增操作的文字说明（不依赖原型截图）。 */
    private static String appendManualAppendix(XWPFDocument doc) {
        List<String[]> sections = List.of(
                new String[] {"附录 · 2026-10-27 版新增操作", ""},
                new String[] {"数据与隐私", "进入「我的 → 数据与隐私」，可分别控制两项开关：",
                        "· 解析前脱敏：默认开启，姓名、手机号、邮箱会替换为占位符。",
                        "· 外部 AI 解析：默认关闭。开启后 JD、简历文本和截图可能发送给外部模型；"
                                + "关闭后岗位/简历解析只走本地规则，AI 解读与截图 OCR 不可用。",
                        "开关变更会立即保存，不需要额外提交。"},
                new String[] {"简历与默认版本", "能力库顶部可以切换当前简历（最多 3 份），点当前简历名可重命名或删除。",
                        "「版本记录」列出该简历的历史快照；点「设为默认」后，后续匹配和记录投递默认使用这个版本。",
                        "导入简历文件时，识别结果会写入当前简历并自动生成新的版本快照。"},
                new String[] {"投递台账", "投递页右上角「≡」打开筛选：可按岗位族、投递时间和“只看有逾期待办的投递”过滤。",
                        "投递详情里 10 分钟内可以点「撤销最近一次」，追加反向事件回到上一个状态；超过 10 分钟只能继续推进或撤销投递。",
                        "记录投递时需要选择简历；如果该岗位最新报告属于所选简历，会自动带上匹配报告和分数。"},
                new String[] {"岗位合并与删除", "导入重复 JD 时会弹出重复提示：可以「合并到已有岗位」，也可以「这是另一个岗位，继续新建」。",
                        "只有没有投递、也没有匹配报告的岗位才显示「删除岗位」；否则请改为放弃岗或先处理关联记录。"},
                new String[] {"导出与注销", "「我的 → 导出」可以查看导出历史；文件 24 小时后过期，过期任务不能下载。",
                        "注销账号需要手动输入「确认注销」，再次确认后立即永久删除账号与业务数据，没有冷静期，也无法恢复。",
                        "建议注销前先导出需要保留的数据。"},
                new String[] {"统计与提醒", "画像页的面试率、Offer 率使用 21 天成熟窗口；样本不足 10 条时只显示绝对数和“样本不足”，"
                        + "达到 10 条后显示百分比与 Wilson 95% 区间。",
                        "截止提醒任务不能直接标为完成；记录投递或点「跳过」后才会结束。",
                        "岗位解析为同步：保存后立即返回结果，失败时保留原文可重试。"});
        int lines = 0;
        for (String[] section : sections) {
            XWPFParagraph heading = doc.createParagraph();
            heading.setStyle("Heading2");
            heading.createRun().setText(section[0]);
            lines++;
            for (int i = 1; i < section.length; i++) {
                if (section[i].isEmpty()) {
                    continue;
                }
                XWPFParagraph paragraph = doc.createParagraph();
                paragraph.createRun().setText(section[i]);
                lines++;
            }
        }
        return "已追加 " + lines + " 行";
    }

    // ---------------------------------------------------------------- 接口文档

    private static void fixApi(Path in, Path out) throws IOException {
        try (XWPFDocument doc = open(in)) {
            List<String> result = new ArrayList<>();
            // 1) 岗位决策三态：枚举、示例、说明
            result.add("decision 枚举: " + replaceAll(doc,
                    "UNDECIDED / STASHED / APPLIED / ABANDONED", "STASHED / APPLIED / ABANDONED"));
            result.add("筛选示例: " + replaceAll(doc, "decision=UNDECIDED", "decision=STASHED"));
            result.add("SQL 示例: " + replaceAll(doc, "decision='UNDECIDED'", "decision='STASHED'"));
            result.add("投递说明: " + replaceAll(doc,
                    "jobs.decision=STASHED/UNDECIDED", "jobs.decision=STASHED"));
            // 2) 取消暂存接口整节删除
            result.add("取消暂存: " + removeSection(doc, "DELETE /jobs/{id}/stash"));
            // 3) 多简历相关措辞
            result.add("版本名范围: " + replaceAll(doc, "≤ 32 字，用户内唯一", "≤ 32 字，同一份简历内唯一"));
            result.add("默认版本措辞: " + replaceAll(doc, "默认取当前默认版本", "默认取当前简历的默认版本"));
            result.add("GET /resume 用途: " + replaceAll(doc,
                    "用途：当前默认简历版本与条目",
                    "用途：当前简历、该简历的能力条目与版本列表；同时返回可切换的简历清单（最多 3 份）"));
            // 4) 版本信息：封面摘要、新增说明、变更记录追加
            result.add("封面摘要: " + replaceParagraphContaining(doc, "对应需求：PRD v0.3.10",
                    "v1.9.3 | 2026-10-27 | 对应需求：PRD v0.3.13 | 对应原型：原型 v2.1（42 屏） | "
                            + "对应 schema：v1.16（用户端）+ v1.9（管理端） | 对应 OpenAPI：1.9.3（用户端）+ 1.9.1（管理端）"));
            result.add("新增版本说明: " + insertParagraphAfterIfMissing(doc, "v1.9.1（2026-10-24）",
                    "v1.9.2（2026-10-27）",
                    "v1.9.2（2026-10-27）：岗位决策收敛为暂存岗 / 已投岗 / 放弃岗三种，新建岗位即为暂存，"
                            + "并下线「取消暂存」接口；新增最多 3 份简历的新建 / 重命名 / 切换 / 删除接口，"
                            + "版本名与默认版本改为按简历维度唯一。"));
            result.add("v1.9.3 版本说明: " + insertParagraphAfterIfMissing(doc, "v1.9.2（2026-10-27）",
                    "v1.9.3（2026-10-27）",
                    "v1.9.3（2026-10-27）：新增外部 AI 授权、同步解析口径、注销立即删除、投递撤销与筛选、"
                            + "简历默认版本、统计 Wilson 区间、导出历史与下载、AI 解读等接口与字段；"
                            + "字段名统一为 snake_case，旧 /metrics 与重复岗位令牌流标记为历史口径。"));
            result.add("变更记录追加: " + appendRowIfMissing(doc, 0,
                    "v1.9.2", "v1.9.2", "2026-10-27",
                    "岗位决策三态（暂存岗 / 已投岗 / 放弃岗）并移除取消暂存接口；新增 /resume/resumes 系列接口支持最多 3 份简历"));
            result.add("v1.9.3 记录: " + appendRowIfMissing(doc, 0,
                    "v1.9.3", "v1.9.3", "2026-10-27",
                    "外部 AI 授权、同步解析、立即注销、投递撤销/筛选、简历默认版本、统计区间、导出历史与下载"));
            // 5) 多简历接口章节
            result.add("多简历章节: " + insertResumeSections(doc));
            // 6) 当前实现口径：同步解析、AI 授权、立即注销、新增接口与字段
            result.add("当前实现口径: " + insertCurrentImplementation(doc));
            result.add("注销立即删除: " + replaceParagraphContaining(doc, "注销账号：进入 7 天冷静期",
                    "注销账号：确认后立即物理删除，不保留冷静期；需手动输入「确认注销」，删除后无法恢复。"));
            result.add("注销响应: " + replaceParagraphContaining(doc, "\"status\": \"PENDING_DELETE\", \"purge_at\"",
                    "{ \"code\": 0, \"data\": { \"status\": \"DELETED\" } }"));
            result.add("注销错误: " + replaceParagraphContaining(doc, "40902 已在冷静期",
                    "错误：40001 确认文案不符；40101 未登录"));
            result.add("注销状态用途: " + replaceParagraphContaining(doc, "查询注销冷静期状态",
                    "用途：查询注销工单状态（用户端立即删除后通常直接返回 DELETED；无工单时返回 ACTIVE）　|　鉴权：Bearer 必需"));
            result.add("撤销注销用途: " + replaceParagraphContaining(doc, "冷静期内撤销注销",
                    "用途：兼容接口：仅当注销工单尚未清理时可撤销；立即删除完成后返回 40902　|　鉴权：Bearer 必需"));
            result.add("撤销注销错误: " + replaceParagraphContaining(doc, "40902 已过冷静期",
                    "错误：40902 工单已清理或不存在，无法撤销"));
            result.add("注销状态示例: " + replaceParagraphContaining(doc, "\"status\": \"PENDING_DELETE\", \"requested_at\"",
                    "{ \"code\": 0, \"data\": { \"status\": \"DELETED\", \"requested_at\": \"2026-10-21T09:00:00Z\",")
                    + replaceParagraphContaining(doc, "\"purge_at\": \"2026-10-28T09:00:00Z\", \"export_available\"",
                    "\"purge_at\": \"2026-10-27T07:15:00Z\", \"export_available\": false } }"));
            result.add("后台注销字段: " + setCellByRowContains(doc, 48, "7 天冷静期", 1,
                    "注销：立即删除账号与业务数据"));
            result.add("同步解析: " + replaceParagraphContaining(doc, "用途：触发解析（异步",
                    "用途：触发解析（同步：保存后立即解析并返回 PARSED/FAILED；失败保留原文可重试）　|　鉴权：Bearer 必需"));
            result.add("解析结果: " + replaceParagraphContaining(doc, "用途：查询解析进度与结果",
                    "用途：查询解析结果（当前同步解析，通常直接返回 PARSED/FAILED，不再轮询阶段）　|　鉴权：Bearer 必需"));
            result.add("解析错误: " + replaceParagraphContaining(doc, "错误：40401；超 120s",
                    "错误：40401；解析失败时保留原文，可重新解析"));
            result.add("合并接口用途: " + replaceParagraphContaining(doc, "[DEPRECATED · v1.5 删除]",
                    "用途：合并重复岗位：把本次 JD 追加为已有岗位的来源并重新解析，保留已有投递、报告和时间线　|　鉴权：Bearer 必需"));
            result.add("删除岗位用途: " + replaceParagraphContaining(doc, "用途：删除岗位（有有效投递时需显式级联）",
                    "用途：删除岗位（仅当没有投递且没有匹配报告时允许；软删）　|　鉴权：Bearer 必需"));
            result.add("要求项方法: " + replaceExact(doc, "PUT /jobs/{id}/requirements",
                    "PATCH /jobs/{id}/requirements"));
            result.add("要求项兼容说明: " + insertParagraphAfter(doc, "PATCH /jobs/{id}/requirements",
                    "同时支持 POST /jobs/{id}/requirements 作为兼容入口，请求体与 PATCH 相同；PUT 已下线。"));
            result.add("重复令牌接口: " + replaceParagraphContaining(doc, "处理判重结果",
                    "用途：[DEPRECATED] 旧版重复岗位令牌流已由 POST /jobs 的 40902 + duplicate_job_id 替代；当前不实现，客户端改用 ignore_duplicate 或 POST /jobs/{id}/merge。"));
            result.add("重复岗位错误: " + replaceParagraphContaining(doc, "40902 判重命中",
                    "错误：40001 原文为空或超长；40902 判重命中——返回 duplicate_job_id（兼容 draft_job_id），"
                            + "客户端可选择合并到已有岗位、带 ignore_duplicate=true 继续新建，或取消。"));
            result.add("新建岗位用途: " + replaceParagraphContaining(doc, "用途：导入岗位：保存 JD 原文",
                    "用途：导入岗位：支持粘贴文本、链接抓取和截图 OCR（OCR 需外部 AI 授权）；保存后同步解析，新建即为暂存岗　|　鉴权：Bearer 必需"));
            result.add("新建岗位字段: " + insertParagraphAfter(doc, "用途：导入岗位",
                    "请求新增 ignore_duplicate（boolean）：判重命中时若为 true 则跳过判重继续新建。"
                            + "请求字段还包括 source_type（TEXT/LINK/SCREENSHOT）、source_url、decision（STASHED/APPLIED/ABANDONED）和 abandon_reason。"));
            result.add("筛选参数: " + insertParagraphAfter(doc, "用途：投递台账",
                    "查询参数：status、job_family、applied_after（YYYY-MM-DD）、overdue、q、limit、cursor；"
                            + "响应项包含 resume_id / resume_name / resume_version_id / resume_version_name / resume_deleted。"));
            result.add("投递创建: " + insertParagraphAfter(doc, "用途：创建投递",
                    "记录投递时选择简历：默认使用所选简历的默认版本；若最新报告属于该简历，则自动关联 report_id。"
                            + "同一岗位已有投递时返回 40902。"));
            result.add("投递详情: " + insertParagraphAfter(doc, "用途：投递详情",
                    "当前响应结构：application、job、interviews、reviews、latest_event、allowed_transitions、can_revert；"
                            + "旧示例中的 events / tasks 已分别收敛到 latest_event 与 application.next_task。"));
            result.add("Me 示例: " + replaceParagraphContaining(doc, "\"data\": { \"id\": \"1024\", \"nickname\": \"陈同学\"",
                    "{ \"code\": 0, \"data\": { \"id\": \"1024\", \"nickname\": \"陈同学\", "
                            + "\"avatar_url\": \"/files/avatars/9.png\", \"city\": \"杭州\", "
                            + "\"desensitize_before_parse\": true, \"ai_consent\": false,"));
            result.add("Me 计数: " + replaceParagraphContaining(doc, "\"counts\": { \"jobs\": 31",
                    "\"counts\": { \"jobs\": 31, \"applications\": 82, \"active_applications\": 5, "
                            + "\"tasks_today\": 3, \"resume_items\": 18 } } }"));
            result.add("投递创建响应: " + replaceParagraphInSection(doc, "POST /applications",
                    "\"data\": { \"id\": \"app_771\"",
                    "{ \"code\": 0, \"data\": { \"id\": \"app_771\", \"job_id\": \"9044\", "
                            + "\"current_status\": \"ASSESSMENT\", \"version\": 1, \"resume_id\": \"1\", "
                            + "\"resume_name\": \"Java 后端版\", \"resume_version_id\": \"rv_3\", "
                            + "\"resume_version_name\": \"v3-后端版\", \"resume_deleted\": false,")
                    + replaceParagraphInSection(doc, "POST /applications",
                    "\"event\": { \"id\": \"ev_9001\"",
                    "\"next_task\": null, \"version\": 1 } }"));
            result.add("投递详情示例: " + replaceParagraphInSection(doc, "GET /applications/{id}",
                    "\"data\": { \"id\": \"app_771\"",
                    "{ \"code\": 0, \"data\": { \"application\": { \"id\": \"app_771\", \"current_status\": \"ASSESSMENT\", "
                            + "\"version\": 4, \"resume_id\": \"1\", \"resume_name\": \"Java 后端版\", "
                            + "\"resume_version_id\": \"rv_3\", \"resume_version_name\": \"v3-后端版\", "
                            + "\"resume_deleted\": false, \"report_id\": \"rep_501\" }, "
                            + "\"job\": { \"id\": \"9044\", \"company\": \"示例科技\", \"title\": \"Java 后端\" },")
                    + replaceParagraphInSection(doc, "GET /applications/{id}",
                    "\"resume_version\": { \"id\": \"rv_3\"",
                    "\"latest_event\": { \"id\": \"ev_9002\", \"seq\": 2, \"type\": \"STATUS_CHANGE\", "
                            + "\"from_status\": \"APPLIED\", \"to_status\": \"ASSESSMENT\" },")
                    + replaceParagraphInSection(doc, "GET /applications/{id}",
                    "\"events\": [ { \"id\": \"ev_9001\"", "\"reviews\": [],")
                    + replaceParagraphInSection(doc, "GET /applications/{id}",
                    "\"to_status\": \"APPLIED\", \"occurred_at\"",
                    "\"allowed_transitions\": [\"TECH1\", \"WITHDRAWN\"],")
                    + replaceParagraphInSection(doc, "GET /applications/{id}",
                    "\"interviews\": [ { \"id\": \"iv_31\"", "\"interviews\": [],")
                    + replaceParagraphInSection(doc, "GET /applications/{id}",
                    "\"completed_at\": null, \"result\": \"PENDING\"",
                    "\"can_revert\": true } }")
                    + replaceParagraphInSection(doc, "GET /applications/{id}",
                    "\"tasks\": [ { \"id\": \"task_55\"", ""));
            result.add("任务规则: " + insertParagraphAfter(doc, "用途：完成任务或跳过",
                    "DEADLINE 截止提醒任务不能直接 DONE；只能 SKIP，或先记录投递后由系统自动完成。"));
            result.add("统计旧口径: " + replaceExact(doc, "GET /metrics/funnel",
                    "GET /metrics/funnel（旧口径，已由 /stats/overview 替代）")
                    + replaceExact(doc, "GET /metrics/families",
                    "GET /metrics/families（旧口径，已由 /stats/overview 替代）"));
            result.add("统计替代说明: " + insertParagraphAfter(doc, "GET /metrics/funnel（旧口径",
                    "当前统计统一走 GET /stats/overview：21 天成熟窗口，n<10 只显示绝对数，n>=10 显示 Wilson 95% 区间。"));
            result.add("导出重试: " + replaceExact(doc, "POST /exports/{id}/retry",
                    "POST /exports/{id}/retry（P1，当前未实现）"));
            save(doc, out);
            result.add("封面版本: " + patchDocumentXml(out,
                    "v1.9.2 | 2026-10-27 | 对应需求：PRD v0.3.12 | 对应原型：原型 v2.1（42 屏） | "
                            + "对应 schema：v1.15（用户端）+ v1.9（管理端） | 对应 OpenAPI：1.14.0（用户端）+ 1.9.1（管理端）",
                    "v1.9.3 | 2026-10-27 | 对应需求：PRD v0.3.13 | 对应原型：原型 v2.1（42 屏） | "
                            + "对应 schema：v1.16（用户端）+ v1.9（管理端） | 对应 OpenAPI：1.9.3（用户端）+ 1.9.1（管理端）"));
            result.forEach(log::println);
        }
    }

    /** 在用户端第一章前插入 v1.9.3 当前实现口径，旧章节与本节冲突时以本节为准。 */
    private static String insertCurrentImplementation(XWPFDocument doc) {
        if (findParagraph(doc, "0. 当前实现口径（v1.9.3") != null) {
            return "已存在，跳过";
        }
        XWPFParagraph anchor = findParagraph(doc, "POST /auth/wechat/login");
        if (anchor == null) {
            return "锚点 POST /auth/wechat/login 未找到，跳过";
        }
        List<String[]> sections = List.of(
                new String[] {"0. 当前实现口径（v1.9.3，2026-10-27）",
                        "本版以实际后端为准（OpenAPI 1.9.3，用户端 60 条路径、154 个 schema，字段名为 snake_case）。"
                                + "旧章节未覆盖的接口、字段和规则见本节；本节与旧章节冲突时以本节为准。"},
                new String[] {"0.1 通用、解析与隐私",
                        "岗位解析为同步：POST /jobs 保存后立即解析并返回 PARSED/FAILED；GET /jobs/{id}/parse 只用于补查结果。",
                        "外部 AI 默认关闭（users.ai_consent=0）。未授权时岗位/简历解析只走本地规则；"
                                + "AI 解读、截图 OCR 和显式 LLM 解析返回 50301。用户通过 PATCH /me/privacy 授权或关闭。",
                        "解析前脱敏默认开启；PATCH /me/privacy 可同时修改 desensitize_before_parse 与 ai_consent，至少传一个字段。",
                        "注销为立即删除：DELETE /me 需要 confirm_text=确认注销，物理删除账号与业务数据，不保留 7 天冷静期；"
                                + "仅保留脱敏的注销工单与导出记录用于审计。"},
                new String[] {"0.2 新增与变更接口",
                        "POST /auth/logout：注销当前 refresh token。",
                        "PATCH /me/profile：修改昵称、城市；POST /me/avatar：multipart file 上传头像，返回完整 MeResponse。",
                        "GET/PATCH /me/user-profile：读取/更新结构化画像；behavior 含成熟样本数与 Wilson 95% 区间。",
                        "POST /jobs/imports/link：抓取链接 JD；POST /jobs/imports/image：截图 OCR，必须已授权外部 AI。",
                        "PATCH/POST /jobs/{id}/decision：STASHED / APPLIED / ABANDONED；"
                                + "POST /jobs/{id}/stash 与 /abandon 保留兼容。",
                        "PATCH/POST /jobs/{id}/requirements：替换要求项；PUT 已下线。",
                        "POST /jobs/{id}/merge：合并重复岗位，保留已有投递、报告和时间线；"
                                + "DELETE /jobs/{id}：仅当无投递且无匹配报告时允许。",
                        "POST /jobs 新增 ignore_duplicate；命中重复返回 40902，错误 data 含 duplicate_job_id（兼容 draft_job_id），"
                                + "客户端可改走 merge 或带 ignore_duplicate=true 新建。",
                        "PATCH /resume/versions/{id}/default：把版本设为所属简历的默认版本；"
                                + "POST /resume/items/batch-delete：按 ids 批量删除能力条目。",
                        "GET/POST /reports/{id}/ai-analysis：读取/生成 AI 解读，需要 ai_consent 且服务端配置 AI_API_KEY。",
                        "POST /applications/{id}/withdraw：撤销投递；GET/POST /applications/{id}/reviews：面试复盘；"
                                + "POST /applications/{id}/revert：10 分钟内撤销最近一次状态推进。",
                        "GET /tasks/pending、GET /tasks/done；PATCH /tasks/{id} 对 DEADLINE 任务只接受 SKIP，不能直接 DONE。",
                        "GET /notifications/config：订阅模板与授权状态；GET /exports：导出历史；"
                                + "GET /exports/{id}/download：带 Bearer 下载文件。",
                        "GET /stats/overview：替代旧 /metrics/funnel 与 /metrics/families，返回漏斗、渠道、岗位族与成熟窗口统计。"},
                new String[] {"0.3 字段变更",
                        "MeResponse：id, nickname, avatar_url, city, desensitize_before_parse, ai_consent, agreement_version,"
                                + " notice{wechat, quota_left}, counts{jobs, applications, active_applications, tasks_today, resume_items}。",
                        "ApplicationSummary：id, job_id, application_channel, company, title, city, days_since_change, next_task,"
                                + " current_status, applied_at, match_score, report_id, resume_id, resume_name, resume_version_id,"
                                + " resume_version_name, resume_deleted, version。",
                        "ApplicationDetailResponse：application, job, interviews, reviews, latest_event, allowed_transitions, can_revert。",
                        "MatchReport：resume_version_id, resume_id, resume_name, resume_deleted, resume_version_name, score, raw_score,"
                                + " capped, cap_score, cap_reason, coverage, gate, items, gaps, input_snapshot, engine, engine_version, created_at。",
                        "UserProfile.behavior：applications, matured_applications, interviewed, matured_interviewed, offers,"
                                + " matured_offers, rejections, withdrawn, interview_rate, interview_rate_low, interview_rate_high,"
                                + " offer_rate, offer_rate_low, offer_rate_high, top_families。",
                        "ExportTask：export_id, scope, format, status, progress, row_count, download_url, expires_at, created_at；"
                                + "状态为 RUNNING / DONE / FAILED / EXPIRED / DELIVERED。"},
                new String[] {"0.4 业务规则",
                        "新建岗位即暂存；岗位归属只有 STASHED（暂存岗）/ APPLIED（已投岗）/ ABANDONED（放弃岗）三种。",
                        "记录投递时使用所选简历的默认版本；若该岗位最新报告属于所选简历，则自动关联报告与匹配分。",
                        "匹配报告全局保留最新一份，但报告摘要、报告详情、岗位详情、投递列表和投递详情都带简历与版本来源；"
                                + "简历删除后历史报告仍保留，resume_deleted=true。",
                        "首份报告允许使用空简历版本，input_snapshot.resume_item_ids=[]，前端提示“基于有限信息”，不阻塞首次匹配。",
                        "统计使用 21 天成熟窗口：投递满 21 天或已进入终态才进入分母；n<10 只显示绝对数并提示样本不足，"
                                + "n>=10 显示百分比与 Wilson 95% 区间。",
                        "截止提醒任务不能直接完成；记录投递或 SKIP 后才能结束。",
                        "删除岗位：有投递或匹配报告时返回 40901，需先处理投递/报告或改为放弃岗。",
                        "导出历史保留；文件 24 小时后过期，EXPIRED 任务不可下载，下载接口需要 Bearer Token。"},
                new String[] {"0.5 错误码补充",
                        "40901：非法状态流转——截止任务直接完成、撤销超过 10 分钟、删除受限、状态已变化。",
                        "40902：重复资源——重复岗位、同一岗位已有投递。",
                        "40903：版本冲突（乐观锁 version 不一致）。",
                        "50301：外部 AI 未启用（未配置密钥）或用户未授权。"});
        int lines = 0;
        for (int s = 0; s < sections.size(); s++) {
            String[] section = sections.get(s);
            XWPFParagraph heading = doc.insertNewParagraph(anchor.getCTP().newCursor());
            heading.setStyle(s == 0 ? "Heading1" : "Heading2");
            heading.createRun().setText(section[0]);
            lines++;
            for (int i = 1; i < section.length; i++) {
                XWPFParagraph paragraph = doc.insertNewParagraph(anchor.getCTP().newCursor());
                paragraph.createRun().setText(section[i]);
                lines++;
            }
        }
        return "已插入 " + lines + " 行（当前实现口径）";
    }

    /** 在「POST /resume/items」之前插入多简历管理接口说明。 */
    private static String insertResumeSections(XWPFDocument doc) {
        XWPFParagraph anchor = findParagraph(doc, "POST /resume/items");
        if (anchor == null) {
            return "锚点 POST /resume/items 未找到，跳过";
        }
        List<String[]> sections = List.of(
                new String[] {"POST /resume/resumes",
                        "用途：新建一份简历。一个用户最多保存 3 份，名称在同一用户内唯一；"
                                + "新建成功后自动成为当前简历，后续的能力编辑与匹配都针对当前简历。",
                        "请求字段：name（string，必填，≤ 40 字，用户内唯一）。",
                        "响应示例：{ \"code\": 0, \"data\": { \"id\": \"1\", \"name\": \"Java 后端版\", "
                                + "\"is_current\": true, \"item_count\": 0 } }",
                        "错误：40001 名称为空或已达 3 份上限；40902 简历名已存在。"},
                new String[] {"PATCH /resume/resumes/{id}",
                        "用途：重命名简历，只改名称，不影响条目与历史版本。请求字段：name（string，必填，≤ 40 字）。",
                        "错误：40001 名称为空；40401 简历不存在；40902 简历名已存在。"},
                new String[] {"POST /resume/resumes/{id}/switch",
                        "用途：切换当前简历。切换后能力库列表、默认匹配版本和简历导入的目标都变为这份简历。",
                        "错误：40401 简历不存在。"},
                new String[] {"DELETE /resume/resumes/{id}",
                        "用途：删除一份简历（软删），该简历的能力条目一并软删；已生成的匹配报告与历史版本快照保留。"
                                + "至少要保留一份；删除当前简历时自动切到剩下最早的一份。",
                        "响应示例：{ \"code\": 0, \"data\": { \"deleted\": true } }",
                        "错误：40001 仅剩一份；40401 简历不存在。"});
        int lines = 0;
        for (String[] section : sections) {
            XWPFParagraph heading = doc.insertNewParagraph(anchor.getCTP().newCursor());
            heading.setStyle("Heading2");
            heading.createRun().setText(section[0]);
            lines++;
            for (int i = 1; i < section.length; i++) {
                XWPFParagraph paragraph = doc.insertNewParagraph(anchor.getCTP().newCursor());
                paragraph.createRun().setText(section[i]);
                lines++;
            }
        }
        return "已插入 " + lines + " 行（4 个接口）";
    }

    // ------------------------------------------------------------ 通用文档修订

    /** 在整份文档的段落和表格中替换一段文字，并输出到新文件。 */
    private static void replaceDoc(Path in, Path out, String oldText, String newText) throws IOException {
        try (XWPFDocument doc = open(in)) {
            int count = replaceAll(doc, oldText, newText);
            save(doc, out);
            log.println("replaced " + count + " occurrence(s): " + oldText);
        }
    }

    // ------------------------------------------------------------ 数据库设计文档

    private static void fixDb(Path in, Path out) throws IOException {
        try (XWPFDocument doc = open(in)) {
            List<String> result = new ArrayList<>();
            // 1) 岗位决策：枚举与默认值
            result.add("decision 枚举: " + replaceAll(doc,
                    "UNDECIDED / STASHED / APPLIED / ABANDONED", "STASHED / APPLIED / ABANDONED"));
            result.add("decision 默认值: " + replaceExact(doc, "UNDECIDED", "STASHED"));
            // 2) 表数量：31 张（用户端 22 + 管理端 9）
            result.add("表数量（封面）: " + replaceAll(doc,
                    "MySQL 8.0.16+ · 30 张表", "MySQL 8.0.16+ · 31 张表"));
            result.add("表数量（范围说明）: " + replaceAll(doc,
                    "共 30 张表：用户端 21 张、管理端 9 张。", "共 31 张表：用户端 22 张、管理端 9 张。"));
            result.add("表数量（清单说明）: " + replaceAll(doc, "列出 30 张表", "列出 31 张表"));
            result.add("表数量（上线检查）: " + replaceAll(doc, "表数量 = 30", "表数量 = 31"));
            // 3) 表清单补 resumes 行（放在 resume_versions 之后，保持字母序）
            result.add("表清单补行: " + insertRowAfterCellTextIfMissing(doc, 0, "resume_versions",
                    "resumes", "用户端", "user_id, name, is_current", "用户简历（最多 3 份，可切换）"));
            // 4) 字段表：条目与版本补 resume_id，默认版本键改名
            result.add("resume_imports 字段: " + insertRowAfterCellTextIfMissing(doc, 23, "user_id",
                    "resume_id", "bigint unsigned", "是", "NULL", "MUL", "上传时绑定的目标简历；简历软删后保留引用"));
            result.add("resume_items 字段: " + insertRowAfterCellTextIfMissing(doc, 24, "user_id",
                    "resume_id", "bigint unsigned", "否", "—", "MUL", "所属简历"));
            result.add("resume_versions 字段: " + insertRowAfterCellTextIfMissing(doc, 26, "user_id",
                    "resume_id", "bigint unsigned", "否", "—", "MUL", "所属简历；版本名与默认版本在该简历内唯一"));
            result.add("resume_versions 默认键: " + setCellByFirstCell(doc, 26, "default_user_id", 0, "default_resume_id")
                    + setCellByFirstCell(doc, 26, "default_resume_id", 5, "默认版本按简历维度唯一"));
            result.add("resume_versions 名称说明: " + setCellByFirstCell(doc, 26, "name", 5, "同一份简历内唯一"));
            // 5) users 新增头像、城市与两个隐私开关
            result.add("users.avatar_url: " + insertRowAfterCellTextIfMissing(doc, 31, "nickname",
                    "avatar_url", "varchar(512)", "是", "NULL", "—", "头像相对路径"));
            result.add("users.city: " + insertRowAfterCellTextIfMissing(doc, 31, "avatar_url",
                    "city", "varchar(64)", "是", "NULL", "—", "常驻城市，用于城市硬门槛"));
            result.add("users.desensitize: " + insertRowAfterCellTextIfMissing(doc, 31, "city",
                    "desensitize_before_parse", "tinyint(1)", "否", "1", "—", "解析前是否对姓名/手机/邮箱脱敏"));
            result.add("users.ai_consent: " + insertRowAfterCellTextIfMissing(doc, 31, "desensitize_before_parse",
                    "ai_consent", "tinyint(1)", "否", "0", "—", "是否授权外部 AI 处理数据；默认关闭"));
            // 6) 外键清单补齐多简历引入的复合外键
            result.add("FK resume_imports: " + insertRowAfterCellsIfMissing(doc, 32, "reminder_settings", "fk_rs_user", "user_id",
                    "resume_imports", "fk_import_resume", "resume_id", "resumes.id", "NO ACTION")
                    + insertRowAfterCellsIfMissing(doc, 32, "resume_imports", "fk_import_resume", "resume_id",
                    "resume_imports", "fk_import_resume", "user_id", "resumes.user_id", "NO ACTION")
                    + insertRowAfterCellsIfMissing(doc, 32, "resume_imports", "fk_import_version_user", "user_id",
                    "resume_items", "fk_ri_resume", "resume_id", "resumes.id", "NO ACTION")
                    + insertRowAfterCellsIfMissing(doc, 32, "resume_items", "fk_ri_resume", "resume_id",
                    "resume_items", "fk_ri_resume", "user_id", "resumes.user_id", "NO ACTION")
                    + insertRowAfterCellsIfMissing(doc, 32, "resume_optimizations", "fk_opt_user", "user_id",
                    "resume_versions", "fk_rv_resume", "resume_id", "resumes.id", "NO ACTION")
                    + insertRowAfterCellsIfMissing(doc, 32, "resume_versions", "fk_rv_resume", "resume_id",
                    "resume_versions", "fk_rv_resume", "user_id", "resumes.user_id", "NO ACTION")
                    + insertRowAfterCellsIfMissing(doc, 32, "resume_versions", "fk_rv_user", "user_id",
                    "resumes", "fk_resume_user", "user_id", "users.id", "NO ACTION"));
            // 7) resumes 表章节
            result.add("resumes 表章节: " + insertResumeTable(doc));
            // 8) 注销改为立即删除、清理范围与上线检查
            result.add("注销立即删除: " + replaceParagraphContaining(doc, "注销必须经过 7 天冷静期",
                    "注销为立即删除：用户确认后立即写入 deletion_requests（PURGE_QUEUED），同步 users.purge_at，"
                            + "并调用 purge_user 完成清理；没有 7 天冷静期，也没有撤销窗口。"));
            result.add("删除工单约束: " + replaceParagraphContaining(doc, "purge_at 由 CHECK 约束保证不早于",
                    "新增 deletion_requests，user_id 可空并使用 ON DELETE SET NULL；注销改为立即删除后已移除 "
                            + "7 天窗口 CHECK，purge_at 由业务在受理时写入当前时间。"));
            result.add("清理范围: " + replaceParagraphContaining(doc, "清理事务：删除投递、事件",
                    "清理事务：删除投递、事件、面试、复盘、任务、岗位、来源、要求项、报告、简历、简历版本与能力条目、"
                            + "导入记录；exports.user_id/file_key 置空；deletion_requests 置为 PURGED 且 user_id 置空；"
                            + "audit_logs.user_id 置 0；删除 users 行。"));
            result.add("上线检查: " + replaceParagraphContaining(doc, "上线前检查：表数量 = 31",
                    "上线前检查：表数量 = 31；users 含 avatar_url / city / desensitize_before_parse / ai_consent；"
                            + "exports.user_id 可空且 fk_exp_user = SET NULL；deletion_requests 已移除 7 天窗口 CHECK；"
                            + "purge_user 返回 40905；audit_logs 匿名化生效。"));
            result.add("工单章节标题: " + replaceParagraphContaining(doc, "7 天冷静期删除工单",
                    "deletion_requests　注销工单（用户端立即删除，管理端保留脱敏记录）"));
            // 9) 版本信息与迁移顺序说明
            result.add("文档版本: " + replaceExact(doc, "v1.10", "v1.11"));
            result.add("文档日期: " + replaceAll(doc,
                    "2026-10-24 · MySQL 8.0.16+ · 31 张表", "2026-10-27 · MySQL 8.0.16+ · 31 张表"));
            result.add("迁移顺序: " + replaceParagraphContaining(doc, "当前迁移顺序：",
                    "当前迁移顺序：schema-v1.8 基线 → 2026-10-22 简历导入/优化增量 → schema-v1.9-admin 管理端增量 → "
                            + "2026-10-24 起的 schema-v1.10 ~ v1.15 增量（用户画像、AI、简历优化摘要、立即注销、"
                            + "岗位决策三态、多简历）→ 2026-10-27-ai-consent（外部 AI 授权，默认关闭）；"
                            + "增量统一用 backend/scripts/migrate.ps1 执行并登记到 schema_migrations。"));
            result.add("迁移说明: " + replaceParagraphContaining(doc, "当前开发库已执行 schema-v1.8 基线",
                    "当前开发库已执行 schema-v1.8 基线、schema-v1.9-admin 管理端迁移与 docs/migrations 下截至 "
                            + "2026-10-27-ai-consent 的全部增量，表数量与结构以本文档附录为准。"));
            save(doc, out);
            result.forEach(log::println);
        }
    }

    private static String insertResumeTable(XWPFDocument doc) {
        for (XWPFParagraph paragraph : doc.getParagraphs()) {
            String text = paragraph.getText().trim();
            if (text.startsWith("resumes") && text.contains("用户简历（最多 3 份")) {
                return "已存在，跳过";
            }
        }
        XWPFParagraph anchor = null;
        for (XWPFParagraph paragraph : doc.getParagraphs()) {
            String text = paragraph.getText().trim();
            if (text.startsWith("resume_items") && text.contains("能力条目")) {
                anchor = paragraph;
                break;
            }
        }
        if (anchor == null) {
            return "锚点 resume_items 未找到，跳过";
        }
        List<String> lines = List.of(
                "resumes　用户简历（最多 3 份，可切换）",
                "一个用户最多保存 3 份简历，is_current 标记当前正在编辑与参与匹配的那份；能力条目与简历版本都挂在某一份简历下，删除为软删。",
                "字段：id（自增主键）、user_id、name（VARCHAR(40)，同用户内唯一）、is_current（TINYINT(1)，默认 0）、"
                        + "created_at、updated_at、deleted_at。",
                "生成列：active_user_id（未删除时等于 user_id，支撑 uk_user_name_active）、"
                        + "current_user_id（is_current=1 时等于 user_id，支撑 uk_user_current，保证同一用户只有一份当前简历）。",
                "索引与约束：uk_id_user (id, user_id)、uk_user_name_active (active_user_id, name)、"
                        + "uk_user_current (current_user_id)、fk_resume_user → users(id)。",
                "关联变更：resume_items.resume_id 与 resume_versions.resume_id 均通过 (resume_id, user_id) 复合外键指向 resumes；"
                        + "版本名唯一键由 uk_user_name(user_id, name) 改为 uk_resume_name(resume_id, name)，"
                        + "默认版本唯一键由 default_user_id 改为 default_resume_id(resume_id)。",
                "注销清理：purge_user 在删除 resume_versions、resume_items 之后、users 之前执行 DELETE FROM resumes。");
        int count = 0;
        for (String line : lines) {
            XWPFParagraph paragraph = doc.insertNewParagraph(anchor.getCTP().newCursor());
            paragraph.createRun().setText(line);
            count++;
        }
        return "已插入 " + count + " 行";
    }

    // ---------------------------------------------------------------- 需求文档

    private static void fixPrd(Path in, Path out) throws IOException {
        try (XWPFDocument doc = open(in)) {
            List<String> result = new ArrayList<>();
            result.add("P0 简历策略: " + replaceAll(doc,
                    "P0 由系统自动创建并维护一个默认简历版本；多版本的新建、切换和对比界面进入 P1。",
                    "P0 支持最多 3 份简历，可新建、重命名、切换与删除，每份简历各自维护条目与版本快照；"
                            + "跨简历对比与一键复制进入 P1。"));
            result.add("P0 导入方式: " + replaceAll(doc,
                    "P0 只支持粘贴 JD 文本；链接和截图 OCR 放 P1",
                    "P0 支持粘贴 JD、链接抓取与截图 OCR；截图 OCR 需用户先授权外部 AI，未授权时只支持文本与链接"));
            result.add("同步解析: " + replaceParagraphContaining(doc, "解析为异步任务",
                    "解析为同步任务：保存后立即返回解析结果（PARSED/FAILED），失败保留原文可重试；"
                            + "不再展示轮询阶段进度，客户端也不需要离开页面等待。"));
            result.add("删除岗位: " + replaceParagraphContaining(doc, "删除岗位前检查有效投递",
                    "删除岗位前检查投递与匹配报告；存在任一关联时拒绝删除并提示先处理投递、保留报告或改为放弃岗，"
                            + "不提供级联删除。"));
            result.add("外部 AI 授权位置: " + replaceParagraphContaining(doc, "用户通过微信登录，阅读数据使用说明",
                    "用户通过微信登录并同意协议；外部模型授权在「我的 → 数据与隐私」单独开关，默认关闭，可随时撤回。"
                            + "未授权时岗位/简历解析只走本地规则，AI 解读与截图 OCR 不可用。"));
            result.add("样本不足说明: " + insertParagraphAfter(doc, "观察窗口默认 21 天",
                    "样本不足时（n<10）只显示绝对数与“样本不足”，不显示百分比或 Wilson 区间；"
                            + "样本达到 10 条后再显示百分比与 Wilson 95% 区间，避免把区间下限当成承诺。"));
            result.add("P1 清单（范围）: " + replaceAll(doc,
                    "完整简历版本管理和单岗位作战包", "完整的简历版本对比回滚和单岗位作战包"));
            result.add("P1 清单（列表）: " + replaceAll(doc,
                    "截图 OCR、简历版本管理和面试复盘", "截图 OCR、简历版本对比回滚和面试复盘"));
            result.add("暂存岗位规则: " + replaceAll(doc,
                    "暂存岗位：进暂存列表，不建投递、不进漏斗、不发提醒",
                    "暂存岗位：新建岗位即为暂存（暂存岗），进暂存列表，不建投递、不进漏斗、不发提醒；"
                            + "岗位归属只有暂存岗 / 已投岗 / 放弃岗三种"));
            result.add("文档信息表版本: " + replaceExact(doc, "v0.3.12", "v0.3.13"));
            result.add("文档摘要行: " + replaceParagraphContaining(doc, "MVP 开发基线 + 运营管理端",
                    "v0.3.13 | 2026-10-27 | MVP 开发基线 + 运营管理端（对齐接口 v1.9.3 / OpenAPI 1.9.3 + 1.9.1、"
                            + "数据库 v1.11、原型 v2.1）"));
            save(doc, out);
            result.forEach(log::println);
        }
    }

    // ---------------------------------------------------------------- 手册重建

    /** 手册第二部分的标题：它之前的内容会在重建时整体替换。 */
    private static final String PART2_HEADING = "第二部分 · 运营管理后台操作手册";
    /** 截图在文档中的展示宽度（EMU），约 4.83cm。 */
    private static final long SHOT_WIDTH_EMU = 1737360L;

    /**
     * 按内容源重建手册的前半部分（小程序章节），后半部分（运营后台）原样保留。
     *
     * <p>内容源每行一条指令，用第一个竖线分隔指令与内容：
     * <pre>
     *   T1|封面主标题   T2|封面副标题   H1|一级标题   H2|二级标题
     *   P|正文段落      LI|列表项       PB|分页
     *   IMG|图片文件名|图注
     *   TABLE|  TR|列1|列2|列3  ENDTABLE|
     * </pre>
     */
    private static void rebuildManual(Path source, Path oldManual, Path imageDir, Path out)
            throws Exception {
        try (XWPFDocument doc = open(oldManual)) {
            // 1) 定位第二部分标题，它之前的内容全部删除
            int anchorIndex = -1;
            List<org.apache.poi.xwpf.usermodel.IBodyElement> elements = doc.getBodyElements();
            for (int i = 0; i < elements.size(); i++) {
                if (elements.get(i) instanceof XWPFParagraph paragraph
                        && textOf(paragraph).startsWith(PART2_HEADING)) {
                    anchorIndex = i;
                    break;
                }
            }
            if (anchorIndex < 0) {
                throw new IllegalStateException("未找到第二部分标题：" + PART2_HEADING);
            }
            // 列表编号必须在删除前采集：旧的第一部分里才有带 numPr 的 ListParagraph
            org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr listPpr = null;
            for (org.apache.poi.xwpf.usermodel.IBodyElement element : elements) {
                if (element instanceof XWPFParagraph paragraph
                        && "ListParagraph".equals(paragraph.getStyle())) {
                    org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr ppr =
                            paragraph.getCTP().getPPr();
                    if (ppr != null && ppr.getNumPr() != null) {
                        listPpr = (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr) ppr.copy();
                        break;
                    }
                }
            }
            log.printf("第二部分标题位于第 %d 个正文元素，删除其之前的 %d 个元素%n", anchorIndex, anchorIndex);
            for (int i = anchorIndex - 1; i >= 0; i--) {
                doc.removeBodyElement(i);
            }
            XWPFParagraph anchor = null;
            for (XWPFParagraph paragraph : doc.getParagraphs()) {
                if (textOf(paragraph).startsWith(PART2_HEADING)) {
                    anchor = paragraph;
                    break;
                }
            }
            if (anchor == null) {
                throw new IllegalStateException("删除后未找到锚点段落");
            }

            // 2) 表格边框从保留下来的第二部分借一张表的样式
            org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr tablePr = null;
            for (XWPFTable table : doc.getTables()) {
                if (table.getCTTbl() != null && table.getCTTbl().getTblPr() != null) {
                    tablePr = (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr)
                            table.getCTTbl().getTblPr().copy();
                    break;
                }
            }

            // 3) 逐条渲染指令
            int inserted = 0;
            int images = 0;
            int tables = 0;
            XWPFTable currentTable = null;
            boolean tableHeaderPending = false;
            List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);
            for (String raw : lines) {
                String line = raw.strip();
                if (line.isEmpty()) {
                    continue;
                }
                int bar = line.indexOf('|');
                String kind = bar < 0 ? line : line.substring(0, bar);
                String rest = bar < 0 ? "" : line.substring(bar + 1);
                switch (kind) {
                    case "T1" -> {
                        XWPFParagraph paragraph = insertBefore(doc, anchor);
                        paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
                        XWPFRun run = paragraph.createRun();
                        run.setBold(true);
                        run.setFontSize(26);
                        run.setText(rest);
                        inserted++;
                    }
                    case "T2" -> {
                        XWPFParagraph paragraph = insertBefore(doc, anchor);
                        paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
                        XWPFRun run = paragraph.createRun();
                        run.setFontSize(11);
                        run.setColor("5A5A5A");
                        run.setText(rest);
                        inserted++;
                    }
                    case "H1", "H2" -> {
                        XWPFParagraph paragraph = insertBefore(doc, anchor);
                        paragraph.setStyle("H1".equals(kind) ? "Heading1" : "Heading2");
                        paragraph.createRun().setText(rest);
                        inserted++;
                    }
                    case "P" -> {
                        XWPFParagraph paragraph = insertBefore(doc, anchor);
                        paragraph.createRun().setText(rest);
                        inserted++;
                    }
                    case "LI" -> {
                        XWPFParagraph paragraph = insertBefore(doc, anchor);
                        paragraph.setStyle("ListParagraph");
                        if (listPpr != null) {
                            paragraph.getCTP().setPPr(
                                    (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr) listPpr.copy());
                        }
                        paragraph.createRun().setText(listPpr != null ? rest : "· " + rest);
                        inserted++;
                    }
                    case "PB" -> {
                        XWPFParagraph paragraph = insertBefore(doc, anchor);
                        paragraph.createRun().addBreak(org.apache.poi.xwpf.usermodel.BreakType.PAGE);
                        inserted++;
                    }
                    case "IMG" -> {
                        images += insertShot(doc, anchor, imageDir, rest);
                        inserted++;
                    }
                    case "TABLE" -> {
                        currentTable = doc.insertNewTbl(anchor.getCTP().newCursor());
                        if (tablePr != null) {
                            currentTable.getCTTbl().setTblPr(
                                    (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr) tablePr.copy());
                        }
                        tableHeaderPending = true;
                        tables++;
                    }
                    case "TR" -> {
                        if (currentTable == null) {
                            throw new IllegalStateException("TR 出现在 TABLE 之外：" + rest);
                        }
                        fillTableRow(currentTable, rest.split("\\|", -1), tableHeaderPending);
                        tableHeaderPending = false;
                        inserted++;
                    }
                    case "ENDTABLE" -> currentTable = null;
                    default -> throw new IllegalStateException("未知指令：" + kind);
                }
            }
            int pruned = pruneOrphanImages(doc);
            save(doc, out);
            log.printf("rebuild-manual: 新插入元素 %d 个，图片 %d 张，表格 %d 张；列表编号=%s，表格边框=%s，清理孤儿图片=%d%n",
                    inserted, images, tables, listPpr != null, tablePr != null, pruned);
        }
    }

    /**
     * 按内容源重建第二部分（运营后台章节）：保留第一部分，删除第二部分标题及其后所有内容，
     * 再把源文本逐条追加到正文末尾（始终插在 sectPr 之前，保证节属性仍在正文最后）。
     */
    private static void rebuildAdmin(Path source, Path oldManual, Path imageDir, Path out)
            throws Exception {
        try (XWPFDocument doc = open(oldManual)) {
            List<org.apache.poi.xwpf.usermodel.IBodyElement> elements = doc.getBodyElements();
            int anchorIndex = -1;
            for (int i = 0; i < elements.size(); i++) {
                if (elements.get(i) instanceof XWPFParagraph paragraph
                        && textOf(paragraph).startsWith(PART2_HEADING)) {
                    anchorIndex = i;
                    break;
                }
            }
            if (anchorIndex < 0) {
                throw new IllegalStateException("未找到第二部分标题：" + PART2_HEADING);
            }
            // 样式必须在删除前采集：列表编号与表格边框只存在于第二部分
            org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr listPpr = null;
            org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr tablePr = null;
            for (org.apache.poi.xwpf.usermodel.IBodyElement element : elements) {
                if (listPpr == null && element instanceof XWPFParagraph paragraph
                        && "ListParagraph".equals(paragraph.getStyle())) {
                    org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr ppr =
                            paragraph.getCTP().getPPr();
                    if (ppr != null && ppr.getNumPr() != null) {
                        listPpr = (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr) ppr.copy();
                    }
                }
            }
            for (XWPFTable table : doc.getTables()) {
                if (table.getCTTbl() != null && table.getCTTbl().getTblPr() != null) {
                    tablePr = (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr)
                            table.getCTTbl().getTblPr().copy();
                    break;
                }
            }
            log.printf("第二部分标题位于第 %d 个正文元素，删除其及之后的 %d 个元素%n",
                    anchorIndex, elements.size() - anchorIndex);
            for (int i = elements.size() - 1; i >= anchorIndex; i--) {
                doc.removeBodyElement(i);
            }

            int inserted = 0;
            int images = 0;
            int tables = 0;
            XWPFTable currentTable = null;
            boolean tableHeaderPending = false;
            List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);
            for (String raw : lines) {
                String line = raw.strip();
                if (line.isEmpty()) {
                    continue;
                }
                int bar = line.indexOf('|');
                String kind = bar < 0 ? line : line.substring(0, bar);
                String rest = bar < 0 ? "" : line.substring(bar + 1);
                switch (kind) {
                    case "T1" -> {
                        XWPFParagraph paragraph = appendParagraph(doc);
                        paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
                        XWPFRun run = paragraph.createRun();
                        run.setBold(true);
                        run.setFontSize(26);
                        run.setText(rest);
                        inserted++;
                    }
                    case "T2" -> {
                        XWPFParagraph paragraph = appendParagraph(doc);
                        paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
                        XWPFRun run = paragraph.createRun();
                        run.setFontSize(11);
                        run.setColor("5A5A5A");
                        run.setText(rest);
                        inserted++;
                    }
                    case "H1", "H2" -> {
                        XWPFParagraph paragraph = appendParagraph(doc);
                        paragraph.setStyle("H1".equals(kind) ? "Heading1" : "Heading2");
                        paragraph.createRun().setText(rest);
                        inserted++;
                    }
                    case "P" -> {
                        XWPFParagraph paragraph = appendParagraph(doc);
                        paragraph.createRun().setText(rest);
                        inserted++;
                    }
                    case "LI" -> {
                        XWPFParagraph paragraph = appendParagraph(doc);
                        paragraph.setStyle("ListParagraph");
                        if (listPpr != null) {
                            paragraph.getCTP().setPPr(
                                    (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr) listPpr.copy());
                        }
                        paragraph.createRun().setText(listPpr != null ? rest : "· " + rest);
                        inserted++;
                    }
                    case "PB" -> {
                        XWPFParagraph paragraph = appendParagraph(doc);
                        paragraph.createRun().addBreak(org.apache.poi.xwpf.usermodel.BreakType.PAGE);
                        inserted++;
                    }
                    case "IMG" -> {
                        images += appendShot(doc, imageDir, rest);
                        inserted++;
                    }
                    case "TABLE" -> {
                        currentTable = appendTable(doc);
                        if (tablePr != null) {
                            currentTable.getCTTbl().setTblPr(
                                    (org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTblPr) tablePr.copy());
                        }
                        tableHeaderPending = true;
                        tables++;
                    }
                    case "TR" -> {
                        if (currentTable == null) {
                            throw new IllegalStateException("TR 出现在 TABLE 之外：" + rest);
                        }
                        fillTableRow(currentTable, rest.split("\\|", -1), tableHeaderPending);
                        tableHeaderPending = false;
                        inserted++;
                    }
                    case "ENDTABLE" -> currentTable = null;
                    default -> throw new IllegalStateException("未知指令：" + kind);
                }
            }
            int pruned = pruneOrphanImages(doc);
            save(doc, out);
            log.printf("rebuild-admin: 新插入元素 %d 个，图片 %d 张，表格 %d 张；列表编号=%s，表格边框=%s，清理孤儿图片=%d%n",
                    inserted, images, tables, listPpr != null, tablePr != null, pruned);
        }
    }

    /** 在正文末尾追加段落：插在 sectPr 之前，避免把节属性挤到正文中间。 */
    private static XWPFParagraph appendParagraph(XWPFDocument doc) {
        org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr sectPr =
                doc.getDocument().getBody().getSectPr();
        if (sectPr != null) {
            org.apache.xmlbeans.XmlCursor cursor = sectPr.newCursor();
            try {
                return doc.insertNewParagraph(cursor);
            } finally {
                cursor.dispose();
            }
        }
        return doc.createParagraph();
    }

    private static XWPFTable appendTable(XWPFDocument doc) {
        org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr sectPr =
                doc.getDocument().getBody().getSectPr();
        if (sectPr != null) {
            org.apache.xmlbeans.XmlCursor cursor = sectPr.newCursor();
            try {
                return doc.insertNewTbl(cursor);
            } finally {
                cursor.dispose();
            }
        }
        return doc.createTable();
    }

    /** 在正文末尾追加截图与图注。 */
    private static int appendShot(XWPFDocument doc, Path imageDir, String spec) throws IOException {
        int bar = spec.indexOf('|');
        String file = bar < 0 ? spec : spec.substring(0, bar);
        String caption = bar < 0 ? "" : spec.substring(bar + 1);
        Path path = imageDir.resolve(file);
        if (!Files.exists(path)) {
            throw new IOException("截图不存在：" + path);
        }
        int[] size = pngSize(path);
        int widthEmu = (int) SHOT_WIDTH_EMU;
        int heightEmu = (int) Math.round(SHOT_WIDTH_EMU * (double) size[1] / size[0]);
        XWPFParagraph paragraph = appendParagraph(doc);
        paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
        try (InputStream input = Files.newInputStream(path)) {
            paragraph.createRun().addPicture(input, XWPFDocument.PICTURE_TYPE_PNG, file, widthEmu, heightEmu);
        } catch (org.apache.poi.openxml4j.exceptions.InvalidFormatException ex) {
            throw new IOException("插入图片失败：" + file, ex);
        }
        if (!caption.isEmpty()) {
            XWPFParagraph captionParagraph = appendParagraph(doc);
            captionParagraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
            XWPFRun run = captionParagraph.createRun();
            run.setFontSize(9);
            run.setColor("5A5A5A");
            run.setText(caption);
        }
        return 1;
    }

    /**
     * 由契约 JSON（SpringDoc 导出）生成接口文档：按 tag 分组，逐端点列出参数、请求体与响应字段。
     *
     * <p>以现有 docx 为模板：正文清空但保留 sectPr（页面设置）与页眉页脚，
     * 标题沿用模板里的 Heading1 / Heading2 样式，保证与其它交付文档同一套排版。
     */
    private static void generateApiDoc(Path contract, Path template, Path out) throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        String raw = Files.readString(contract, StandardCharsets.UTF_8);
        // PowerShell 的 Out-File -Encoding UTF8 会写 BOM，Jackson 不接受，这里先剥掉
        if (!raw.isEmpty() && raw.charAt(0) == '\uFEFF') {
            raw = raw.substring(1);
        }
        com.fasterxml.jackson.databind.JsonNode root = mapper.readTree(raw);
        try (XWPFDocument doc = open(template)) {
            List<org.apache.poi.xwpf.usermodel.IBodyElement> elements = doc.getBodyElements();
            for (int i = elements.size() - 1; i >= 0; i--) {
                doc.removeBodyElement(i);
            }

            com.fasterxml.jackson.databind.JsonNode info = root.path("info");
            apiTitle(doc, info.path("title").asText("OfferDesk API"), info.path("version").asText(""));
            apiNote(doc, "由 docs/contracts/" + contract.getFileName()
                    + " 自动生成；接口变更后重新导出契约并重跑，不要手改本文档。");

            // 按 tag 分组；没有 tag 的端点按路径首段归类
            java.util.Map<String, List<ApiOp>> groups = new java.util.LinkedHashMap<>();
            java.util.Iterator<java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> paths =
                    root.path("paths").fields();
            while (paths.hasNext()) {
                java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> entry = paths.next();
                String path = entry.getKey();
                for (String method : List.of("get", "post", "put", "patch", "delete")) {
                    com.fasterxml.jackson.databind.JsonNode op = entry.getValue().get(method);
                    if (op == null || op.isNull()) {
                        continue;
                    }
                    String tag = op.path("tags").isArray() && !op.path("tags").isEmpty()
                            ? op.path("tags").get(0).asText() : moduleOf(path);
                    List<ApiOp> list = groups.computeIfAbsent(tag, key -> new ArrayList<>());
                    list.add(new ApiOp(method.toUpperCase(java.util.Locale.ROOT), path, op));
                }
            }

            int total = 0;
            for (java.util.Map.Entry<String, List<ApiOp>> group : groups.entrySet()) {
                apiHeading(doc, 1, group.getKey() + "（" + group.getValue().size() + " 个接口）");
                for (ApiOp api : group.getValue()) {
                    total++;
                    apiHeading(doc, 2, api.method + " " + api.path);
                    String summary = api.op.path("summary").asText("");
                    String description = api.op.path("description").asText("");
                    if (!summary.isBlank()) {
                        apiText(doc, summary);
                    }
                    if (!description.isBlank()) {
                        apiMuted(doc, clip(oneLine(description), 500));
                    }
                    renderParameters(doc, root, api.op);
                    renderRequestBody(doc, root, api.op);
                    renderResponses(doc, root, api.op);
                }
            }
            pruneOrphanImages(doc);
            save(doc, out);
            log.println("new-api-doc: 生成 " + total + " 个端点，分组 " + groups.size() + " 个，输出 " + out);
        }
    }

    private record ApiOp(String method, String path, com.fasterxml.jackson.databind.JsonNode op) {
    }

    private static void renderParameters(XWPFDocument doc, com.fasterxml.jackson.databind.JsonNode root,
            com.fasterxml.jackson.databind.JsonNode op) {
        com.fasterxml.jackson.databind.JsonNode params = op.path("parameters");
        if (!params.isArray() || params.isEmpty()) {
            return;
        }
        apiLabel(doc, "请求参数");
        XWPFTable table = appendTable(doc);
        fillTableRow(table, new String[]{"参数", "位置", "必填", "类型", "说明"}, true);
        for (com.fasterxml.jackson.databind.JsonNode item : params) {
            com.fasterxml.jackson.databind.JsonNode param = deref(root, item);
            fillTableRow(table, new String[]{
                    param.path("name").asText(""),
                    param.path("in").asText(""),
                    param.path("required").asBoolean(false) ? "是" : "否",
                    typeName(root, param.path("schema")),
                    clip(oneLine(param.path("description").asText("")), 120)}, false);
        }
    }

    private static void renderRequestBody(XWPFDocument doc, com.fasterxml.jackson.databind.JsonNode root,
            com.fasterxml.jackson.databind.JsonNode op) {
        com.fasterxml.jackson.databind.JsonNode body = op.path("requestBody");
        com.fasterxml.jackson.databind.JsonNode content = body.path("content");
        if (!content.isObject() || content.isEmpty()) {
            return;
        }
        com.fasterxml.jackson.databind.JsonNode schema = content.elements().next().path("schema");
        String type = typeName(root, schema);
        apiLabel(doc, "请求体" + ("—".equals(type) ? "" : "（" + type + "）"));
        List<String[]> fields = fieldsOf(root, schema);
        if (fields.isEmpty()) {
            apiMuted(doc, "无字段约束（自由对象或未声明 schema）");
            return;
        }
        XWPFTable table = appendTable(doc);
        fillTableRow(table, new String[]{"字段", "类型", "必填", "说明"}, true);
        for (String[] row : fields) {
            fillTableRow(table, row, false);
        }
    }

    private static void renderResponses(XWPFDocument doc, com.fasterxml.jackson.databind.JsonNode root,
            com.fasterxml.jackson.databind.JsonNode op) {
        com.fasterxml.jackson.databind.JsonNode responses = op.path("responses");
        if (!responses.isObject() || responses.isEmpty()) {
            return;
        }
        apiLabel(doc, "响应");
        XWPFTable table = appendTable(doc);
        fillTableRow(table, new String[]{"状态码", "说明", "返回结构"}, true);
        List<String[]> successFields = null;
        String successStatus = null;
        java.util.Iterator<java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> it =
                responses.fields();
        while (it.hasNext()) {
            java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> entry = it.next();
            com.fasterxml.jackson.databind.JsonNode response = deref(root, entry.getValue());
            com.fasterxml.jackson.databind.JsonNode schema = firstContentSchema(response);
            String type = typeName(root, schema);
            fillTableRow(table, new String[]{entry.getKey(),
                    clip(oneLine(response.path("description").asText("")), 80), type}, false);
            if (entry.getKey().startsWith("2") && !"—".equals(type) && successFields == null) {
                List<String[]> fields = fieldsOf(root, schema);
                if (!fields.isEmpty()) {
                    successFields = fields;
                    successStatus = entry.getKey();
                }
            }
        }
        if (successFields != null) {
            apiLabel(doc, "成功返回字段（" + successStatus + "）");
            XWPFTable fieldsTable = appendTable(doc);
            fillTableRow(fieldsTable, new String[]{"字段", "类型", "必填", "说明"}, true);
            for (String[] row : successFields) {
                fillTableRow(fieldsTable, row, false);
            }
        }
    }

    // ------------------------------------------------------------------ 契约解析

    private static com.fasterxml.jackson.databind.JsonNode deref(com.fasterxml.jackson.databind.JsonNode root,
            com.fasterxml.jackson.databind.JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return node;
        }
        if (node.has("$ref")) {
            String ref = node.path("$ref").asText();
            String name = ref.substring(ref.lastIndexOf('/') + 1);
            com.fasterxml.jackson.databind.JsonNode target = root.path("components").path("schemas").path(name);
            if (!target.isMissingNode()) {
                return target;
            }
            com.fasterxml.jackson.databind.JsonNode parameter = root.path("components").path("parameters").path(name);
            return parameter.isMissingNode() ? node : parameter;
        }
        return node;
    }

    /** 合并 allOf（含 $ref）后的对象 schema；非对象原样返回。 */
    private static com.fasterxml.jackson.databind.JsonNode effective(com.fasterxml.jackson.databind.JsonNode root,
            com.fasterxml.jackson.databind.JsonNode schema) {
        com.fasterxml.jackson.databind.JsonNode resolved = deref(root, schema);
        if (resolved == null || !resolved.has("allOf")) {
            return resolved;
        }
        com.fasterxml.jackson.databind.node.ObjectNode merged =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        com.fasterxml.jackson.databind.node.ObjectNode properties = merged.putObject("properties");
        com.fasterxml.jackson.databind.node.ArrayNode required = merged.putArray("required");
        for (com.fasterxml.jackson.databind.JsonNode part : resolved.path("allOf")) {
            com.fasterxml.jackson.databind.JsonNode piece = effective(root, part);
            java.util.Iterator<java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> it =
                    piece.path("properties").fields();
            while (it.hasNext()) {
                java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> entry = it.next();
                properties.set(entry.getKey(), entry.getValue());
            }
            piece.path("required").forEach(node -> required.add(node.asText()));
        }
        java.util.Iterator<java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> own =
                resolved.path("properties").fields();
        while (own.hasNext()) {
            java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> entry = own.next();
            properties.set(entry.getKey(), entry.getValue());
        }
        return merged;
    }

    private static String typeName(com.fasterxml.jackson.databind.JsonNode root,
            com.fasterxml.jackson.databind.JsonNode schema) {
        if (schema == null || schema.isMissingNode() || schema.isNull()) {
            return "—";
        }
        if (schema.has("$ref")) {
            String ref = schema.path("$ref").asText();
            return ref.substring(ref.lastIndexOf('/') + 1);
        }
        com.fasterxml.jackson.databind.JsonNode typeNode = schema.path("type");
        String type;
        if (typeNode.isArray()) {
            List<String> parts = new ArrayList<>();
            typeNode.forEach(node -> parts.add(node.asText()));
            type = String.join("/", parts);
        } else {
            type = typeNode.asText("");
        }
        if ("array".equals(type)) {
            return typeName(root, schema.path("items")) + "[]";
        }
        if (type.isEmpty()) {
            return schema.has("properties") ? "object" : "—";
        }
        String format = schema.path("format").asText("");
        return format.isEmpty() ? type : type + "(" + format + ")";
    }

    /** 顶层字段：字段 / 类型 / 必填 / 说明（含枚举值），最多 40 行，避免一个 schema 占满整页。 */
    private static List<String[]> fieldsOf(com.fasterxml.jackson.databind.JsonNode root,
            com.fasterxml.jackson.databind.JsonNode schema) {
        List<String[]> rows = new ArrayList<>();
        com.fasterxml.jackson.databind.JsonNode resolved = effective(root, schema);
        if (resolved == null || !resolved.has("properties")) {
            return rows;
        }
        java.util.Set<String> required = new java.util.HashSet<>();
        resolved.path("required").forEach(node -> required.add(node.asText()));
        java.util.Iterator<java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> it =
                resolved.path("properties").fields();
        while (it.hasNext() && rows.size() < 40) {
            java.util.Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> entry = it.next();
            String name = entry.getKey();
            com.fasterxml.jackson.databind.JsonNode property = entry.getValue();
            StringBuilder description = new StringBuilder(oneLine(property.path("description").asText("")));
            com.fasterxml.jackson.databind.JsonNode enumNode = property.path("enum");
            if (enumNode.isArray() && !enumNode.isEmpty()) {
                List<String> values = new ArrayList<>();
                enumNode.forEach(node -> values.add(node.asText()));
                description.append(description.isEmpty() ? "" : "；")
                        .append("枚举：").append(String.join(" / ", values));
            }
            rows.add(new String[]{name, typeName(root, property),
                    required.contains(name) ? "是" : "否", clip(description.toString(), 120)});
        }
        return rows;
    }

    private static com.fasterxml.jackson.databind.JsonNode firstContentSchema(
            com.fasterxml.jackson.databind.JsonNode response) {
        com.fasterxml.jackson.databind.JsonNode content = response.path("content");
        if (!content.isObject() || content.isEmpty()) {
            return null;
        }
        return content.elements().next().path("schema");
    }

    /** 没有 tag 时按路径首段归类：/api/v1/jobs/** → jobs，/admin/users/** → users。 */
    private static String moduleOf(String path) {
        List<String> segments = new ArrayList<>();
        for (String part : path.split("/")) {
            if (!part.isBlank()) {
                segments.add(part);
            }
        }
        if (segments.isEmpty()) {
            return "其他";
        }
        if ("api".equals(segments.get(0)) && segments.size() > 2 && "v1".equals(segments.get(1))) {
            return segments.get(2);
        }
        if ("admin".equals(segments.get(0)) && segments.size() > 1) {
            return segments.get(1);
        }
        return segments.get(0);
    }

    // ------------------------------------------------------------------ 排版

    private static void apiTitle(XWPFDocument doc, String title, String version) {
        XWPFParagraph paragraph = appendParagraph(doc);
        paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
        XWPFRun run = paragraph.createRun();
        run.setBold(true);
        run.setFontSize(26);
        run.setText(version.isBlank() ? title : title + " " + version);
    }

    private static void apiNote(XWPFDocument doc, String text) {
        XWPFParagraph paragraph = appendParagraph(doc);
        paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
        XWPFRun run = paragraph.createRun();
        run.setFontSize(10);
        run.setColor("5A5A5A");
        run.setText(text);
    }

    private static void apiHeading(XWPFDocument doc, int level, String text) {
        XWPFParagraph paragraph = appendParagraph(doc);
        paragraph.setStyle(level == 1 ? "Heading1" : "Heading2");
        paragraph.createRun().setText(text);
    }

    private static void apiText(XWPFDocument doc, String text) {
        appendParagraph(doc).createRun().setText(text);
    }

    private static void apiMuted(XWPFDocument doc, String text) {
        XWPFParagraph paragraph = appendParagraph(doc);
        XWPFRun run = paragraph.createRun();
        run.setFontSize(10);
        run.setColor("5A5A5A");
        run.setText(text);
    }

    private static void apiLabel(XWPFDocument doc, String text) {
        XWPFParagraph paragraph = appendParagraph(doc);
        XWPFRun run = paragraph.createRun();
        run.setBold(true);
        run.setFontSize(11);
        run.setText(text);
    }

    private static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("\\s+", " ").trim();
    }

    private static String clip(String value, int max) {
        if (value == null || value.length() <= max) {
            return value == null ? "" : value;
        }
        return value.substring(0, max - 1) + "…";
    }

    /**
     * 删除不再被引用的图片部件。
     * POI 保存时不会回收孤儿图片：重建后旧的原型截图仍留在包里，白占约 7MB。
     */
    private static int pruneOrphanImages(XWPFDocument doc) throws Exception {
        org.apache.poi.openxml4j.opc.OPCPackage pkg = doc.getPackage();
        // 1) 统计正文里真正引用到的关系号
        //    注意：不能用 getPackagePart().getInputStream()——它读到的还是打开文件时的旧 XML，
        //    刚插入的图片会被误判成孤儿。
        java.util.Set<String> used = new java.util.HashSet<>();
        for (org.w3c.dom.Element blip : domDescendants(doc.getDocument().getDomNode(), "blip")) {
            String id = blip.getAttributeNS(R_NS, "embed");
            if (id == null || id.isEmpty()) {
                id = blip.getAttribute("r:embed");
            }
            if (id != null && !id.isEmpty()) {
                used.add(id);
            }
        }
        // 2) 摘掉没被引用的图片关系
        List<org.apache.poi.openxml4j.opc.PackageRelationship> stale = new ArrayList<>();
        for (org.apache.poi.openxml4j.opc.PackageRelationship rel
                : doc.getPackagePart().getRelationships()) {
            if (rel.getRelationshipType() != null && rel.getRelationshipType().endsWith("image")
                    && !used.contains(rel.getId())) {
                stale.add(rel);
            }
        }
        for (org.apache.poi.openxml4j.opc.PackageRelationship rel : stale) {
            doc.getPackagePart().removeRelationship(rel.getId());
        }
        // 3) 回收没有任何关系指向的媒体部件
        java.util.Set<String> targets = new java.util.HashSet<>();
        for (org.apache.poi.openxml4j.opc.PackagePart part : pkg.getParts()) {
            // 关系部件（*.rels）上不能调 getRelationships()，跳过
            if (part.getPartName().getName().endsWith(".rels")) {
                continue;
            }
            for (org.apache.poi.openxml4j.opc.PackageRelationship rel : part.getRelationships()) {
                try {
                    targets.add(rel.getTargetURI().getPath());
                } catch (Exception ex) {
                    log.println("skip target " + rel.getId() + ": " + ex.getMessage());
                }
            }
        }
        int removed = 0;
        for (org.apache.poi.openxml4j.opc.PackagePart part : new ArrayList<>(pkg.getParts())) {
            String name = part.getPartName().getName();
            if (name.startsWith("/word/media/") && !targets.contains(name)) {
                pkg.removePart(part);
                removed++;
            }
        }
        log.printf("清理未被引用的图片关系 %d 个、媒体部件 %d 个%n", stale.size(), removed);
        return removed;
    }

    /** 在锚点之前插入一个空段落；连续插入时顺序与调用顺序一致。 */
    private static XWPFParagraph insertBefore(XWPFDocument doc, XWPFParagraph anchor) {
        return doc.insertNewParagraph(anchor.getCTP().newCursor());
    }

    /** 插入一张截图与它的图注。 */
    private static int insertShot(XWPFDocument doc, XWPFParagraph anchor, Path imageDir, String spec)
            throws IOException {
        int bar = spec.indexOf('|');
        String file = bar < 0 ? spec : spec.substring(0, bar);
        String caption = bar < 0 ? "" : spec.substring(bar + 1);
        Path path = imageDir.resolve(file);
        if (!Files.exists(path)) {
            throw new IOException("截图不存在：" + path);
        }
        int[] size = pngSize(path);
        int widthEmu = (int) SHOT_WIDTH_EMU;
        int heightEmu = (int) Math.round(SHOT_WIDTH_EMU * (double) size[1] / size[0]);
        XWPFParagraph paragraph = insertBefore(doc, anchor);
        paragraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
        try (InputStream input = Files.newInputStream(path)) {
            paragraph.createRun().addPicture(input, XWPFDocument.PICTURE_TYPE_PNG, file, widthEmu, heightEmu);
        } catch (org.apache.poi.openxml4j.exceptions.InvalidFormatException ex) {
            throw new IOException("插入图片失败：" + file, ex);
        }
        if (!caption.isEmpty()) {
            XWPFParagraph captionParagraph = insertBefore(doc, anchor);
            captionParagraph.setAlignment(org.apache.poi.xwpf.usermodel.ParagraphAlignment.CENTER);
            XWPFRun run = captionParagraph.createRun();
            run.setFontSize(9);
            run.setColor("5A5A5A");
            run.setText(caption);
        }
        return 1;
    }

    /** 写入一行表格内容；首行加粗当表头。 */
    private static void fillTableRow(XWPFTable table, String[] values, boolean header) {
        XWPFTableRow row = header ? table.getRow(0) : table.createRow();
        while (row.getTableCells().size() < values.length) {
            row.createCell();
        }
        for (int i = 0; i < values.length; i++) {
            XWPFTableCell cell = row.getCell(i);
            if (cell == null) {
                cell = row.createCell();
            }
            XWPFParagraph paragraph = cell.getParagraphs().get(0);
            XWPFRun run = paragraph.getRuns().isEmpty() ? paragraph.createRun() : paragraph.getRuns().get(0);
            run.setBold(header);
            run.setText(values[i]);
        }
    }

    /** 读 PNG 头里的宽高，用于按原始比例设置文档中的展示尺寸。 */
    private static int[] pngSize(Path path) throws IOException {
        byte[] head = new byte[24];
        try (InputStream input = Files.newInputStream(path)) {
            if (input.readNBytes(head, 0, head.length) < head.length) {
                throw new IOException("PNG 头部不完整：" + path);
            }
        }
        int width = intFromBigEndian(head, 16);
        int height = intFromBigEndian(head, 20);
        if (width <= 0 || height <= 0) {
            throw new IOException("PNG 尺寸异常：" + path + " " + width + "x" + height);
        }
        return new int[]{width, height};
    }

    private static int intFromBigEndian(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 24) | ((bytes[offset + 1] & 0xFF) << 16)
                | ((bytes[offset + 2] & 0xFF) << 8) | (bytes[offset + 3] & 0xFF);
    }

    /** 读段落文字并把异常吞掉：删除元素后偶发 xmlbeans disconnected。 */
    private static String textOf(XWPFParagraph paragraph) {
        try {
            String text = paragraph.getText();
            return text == null ? "" : text.trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    // -------------------------------------------------------------------- 工具

    private static XWPFDocument open(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            return new XWPFDocument(input);
        }
    }

    private static void save(XWPFDocument doc, Path out) throws IOException {
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        try (OutputStream output = Files.newOutputStream(out)) {
            doc.write(output);
        }
        log.println("written: " + out);
    }

    /**
     * 全文档字符串替换：段落、表格单元格、页眉页脚都覆盖。
     * 单个段落读取失败（xmlbeans 偶发 disconnected）时跳过，不影响其他替换。
     */
    private static int replaceAll(XWPFDocument doc, String from, String to) {
        int count = 0;
        for (XWPFParagraph paragraph : safeParagraphs(doc)) {
            String text = safeText(paragraph);
            if (text != null && text.contains(from)) {
                if (rewriteParagraph(paragraph, text.replace(from, to))) {
                    count++;
                }
            }
        }
        return count;
    }

    /** 整段等于 from 时才替换，用于避免误伤（例如表格单元格里的单独枚举值）。 */
    private static int replaceExact(XWPFDocument doc, String from, String to) {
        int count = 0;
        for (XWPFParagraph paragraph : safeParagraphs(doc)) {
            String text = safeText(paragraph);
            if (text != null && text.trim().equals(from)) {
                if (rewriteParagraph(paragraph, to)) {
                    count++;
                }
            }
        }
        return count;
    }

    /** 找到包含关键字的段落并把整段文字替换成新内容。 */
    private static int replaceParagraphContaining(XWPFDocument doc, String keyword, String replacement) {
        for (XWPFParagraph paragraph : safeParagraphs(doc)) {
            String text = safeText(paragraph);
            if (text != null && text.contains(keyword)) {
                return rewriteParagraph(paragraph, replacement) ? 1 : 0;
            }
        }
        return 0;
    }

    /** 读取段落文字，遇到失效包装对象时返回 null 并跳过。 */
    private static String safeText(XWPFParagraph paragraph) {
        try {
            return paragraph.getText();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** 收集可安全访问的段落（正文 + 表格单元格 + 页眉页脚）。 */
    private static List<XWPFParagraph> safeParagraphs(XWPFDocument doc) {
        List<XWPFParagraph> result = new ArrayList<>();
        result.addAll(doc.getParagraphs());
        for (XWPFTable table : doc.getTables()) {
            for (XWPFTableRow row : table.getRows()) {
                for (XWPFTableCell cell : row.getTableCells()) {
                    result.addAll(cell.getParagraphs());
                }
            }
        }
        doc.getHeaderList().forEach(header -> result.addAll(header.getParagraphs()));
        doc.getFooterList().forEach(footer -> result.addAll(footer.getParagraphs()));
        return result;
    }

    private static boolean rewriteParagraph(XWPFParagraph paragraph, String replacement) {
        try {
            List<XWPFRun> runs = paragraph.getRuns();
            if (runs.isEmpty()) {
                return false;
            }
            for (int i = runs.size() - 1; i >= 1; i--) {
                runs.get(i).setText("", 0);
            }
            runs.get(0).setText(replacement, 0);
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** 在关键字段落之后插入一个新段落（用于追加说明，不改原内容）。 */
    private static int insertParagraphAfter(XWPFDocument doc, String keyword, String text) {
        XWPFParagraph anchor = findParagraph(doc, keyword);
        if (anchor == null) {
            return 0;
        }
        XWPFParagraph paragraph = doc.insertNewParagraph(anchor.getCTP().newCursor());
        paragraph.createRun().setText(text);
        return 1;
    }

    /** 段落已存在时跳过，避免重复生成版本说明。 */
    private static String insertParagraphAfterIfMissing(XWPFDocument doc, String keyword,
            String marker, String text) {
        if (findParagraph(doc, marker) != null) {
            return "已存在，跳过（" + marker + "）";
        }
        return insertParagraphAfter(doc, keyword, text) > 0 ? "已插入" : "未找到锚点 " + keyword;
    }

    /** 与 insertParagraphAfter 相同，但用于等宽代码块场景（沿用锚点段落样式）。 */
    private static int insertAfterParagraph(XWPFDocument doc, String keyword, String text) {
        return insertParagraphAfter(doc, keyword, text);
    }

    private static XWPFParagraph findParagraph(XWPFDocument doc, String keyword) {
        for (XWPFParagraph paragraph : doc.getParagraphs()) {
            String text = paragraph.getText();
            if (text != null && text.contains(keyword)) {
                return paragraph;
            }
        }
        return null;
    }

    /** 在指定接口章节内替换第一个包含关键字的段落，避免命中其他章节的相同示例。 */
    private static int replaceParagraphInSection(XWPFDocument doc, String headingText,
            String keyword, String replacement) {
        List<XWPFParagraph> paragraphs = doc.getParagraphs();
        int start = -1;
        for (int i = 0; i < paragraphs.size(); i++) {
            if (headingText.equals(paragraphs.get(i).getText().trim())) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return 0;
        }
        for (int i = start + 1; i < paragraphs.size(); i++) {
            XWPFParagraph paragraph = paragraphs.get(i);
            String text = paragraph.getText().trim();
            if (text.matches("^(GET|POST|PATCH|PUT|DELETE) /.*")) {
                break;
            }
            if (text.contains(keyword)) {
                return rewriteParagraph(paragraph, replacement) ? 1 : 0;
            }
        }
        return 0;
    }

    /** 删除以标题行开头的一整节，直到下一个「方法 + 路径」形式的标题。 */
    private static String removeSection(XWPFDocument doc, String headingText) {
        List<XWPFParagraph> paragraphs = doc.getParagraphs();
        int start = -1;
        for (int i = 0; i < paragraphs.size(); i++) {
            if (headingText.equals(paragraphs.get(i).getText().trim())) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return "未找到标题 " + headingText;
        }
        int end = start + 1;
        while (end < paragraphs.size()) {
            String text = paragraphs.get(end).getText().trim();
            if (text.matches("^(GET|POST|PATCH|PUT|DELETE) /.*")) {
                break;
            }
            end++;
        }
        int removed = 0;
        // 连同标题一起删，从后往前避免下标位移。
        for (int i = Math.min(end, paragraphs.size() - 1); i >= start; i--) {
            int pos = doc.getPosOfParagraph(paragraphs.get(i));
            if (pos >= 0) {
                doc.removeBodyElement(pos);
                removed++;
            }
        }
        return "删除 " + removed + " 段（" + headingText + "）";
    }

    /** 复制最后一行的样式追加一行（保持表格观感一致）。 */
    private static String appendRowLikeLast(XWPFDocument doc, int tableIndex, String... values) {
        List<XWPFTable> tables = doc.getTables();
        if (tableIndex < 0 || tableIndex >= tables.size()) {
            return "表序号越界";
        }
        XWPFTable table = tables.get(tableIndex);
        List<XWPFTableRow> rows = table.getRows();
        if (rows.isEmpty()) {
            return "表为空";
        }
        XWPFTableRow reference = rows.get(rows.size() - 1);
        XWPFTableRow created = table.createRow();
        fillRow(created, reference, values);
        return "已追加一行到表 " + tableIndex;
    }

    /** 首列值已存在时跳过，避免重复追加版本记录。 */
    private static String appendRowIfMissing(XWPFDocument doc, int tableIndex, String firstValue,
            String... values) {
        List<XWPFTable> tables = doc.getTables();
        if (tableIndex >= 0 && tableIndex < tables.size()) {
            for (XWPFTableRow row : tables.get(tableIndex).getRows()) {
                List<XWPFTableCell> cells = row.getTableCells();
                if (!cells.isEmpty() && cellText(cells.get(0)).trim().equals(firstValue)) {
                    return "已存在，跳过（" + firstValue + "）";
                }
            }
        }
        return appendRowLikeLast(doc, tableIndex, values);
    }

    /**
     * 在 docx 保存后直接改写 document.xml，用于文本框里的封面文字（POI 段落遍历覆盖不到）。
     */
    private static int patchDocumentXml(Path docx, String from, String to) throws IOException {
        try (java.nio.file.FileSystem fs = java.nio.file.FileSystems.newFileSystem(docx, java.util.Map.of())) {
            java.nio.file.Path xml = fs.getPath("/word/document.xml");
            String content = Files.readString(xml, StandardCharsets.UTF_8);
            if (!content.contains(from)) {
                return 0;
            }
            Files.writeString(xml, content.replace(from, to), StandardCharsets.UTF_8);
            return 1;
        }
    }

    /**
     * 在「首列等于 anchorText」的那一行后面插入一行，用于保持字母序的表清单。
     */
    private static String insertRowAfterCellText(XWPFDocument doc, int tableIndex, String anchorText,
            String... values) {
        List<XWPFTable> tables = doc.getTables();
        if (tableIndex < 0 || tableIndex >= tables.size()) {
            return "表序号越界";
        }
        XWPFTable table = tables.get(tableIndex);
        int target = -1;
        for (int r = 0; r < table.getRows().size(); r++) {
            List<XWPFTableCell> cells = table.getRow(r).getTableCells();
            if (!cells.isEmpty() && cellText(cells.get(0)).trim().equals(anchorText)) {
                target = r;
                break;
            }
        }
        if (target < 0) {
            return "未找到行 " + anchorText;
        }
        XWPFTableRow reference = table.getRow(target);
        // insertNewTableRow 只创建空行，需要按参考行补齐单元格；直接按位置插入避免 DOM 搬移导致包装对象失效。
        XWPFTableRow created = table.insertNewTableRow(target + 1);
        for (int i = 0; i < reference.getTableCells().size(); i++) {
            created.addNewTableCell();
        }
        fillRow(created, reference, values);
        return "已在 " + anchorText + " 之后插入一行";
    }

    /** 首列已存在时跳过，避免重复插入字段行。 */
    private static String insertRowAfterCellTextIfMissing(XWPFDocument doc, int tableIndex,
            String anchorText, String... values) {
        List<XWPFTable> tables = doc.getTables();
        if (tableIndex >= 0 && tableIndex < tables.size() && values.length > 0) {
            for (XWPFTableRow row : tables.get(tableIndex).getRows()) {
                List<XWPFTableCell> cells = row.getTableCells();
                if (!cells.isEmpty() && cellText(cells.get(0)).trim().equals(values[0])) {
                    return "已存在，跳过（" + values[0] + "）";
                }
            }
        }
        return insertRowAfterCellText(doc, tableIndex, anchorText, values);
    }

    /**
     * 在「前 3 列同时匹配」的那一行后面插入一行，用于外键这类首列重复的表格。
     */
    private static String insertRowAfterCells(XWPFDocument doc, int tableIndex, String firstCell,
            String secondCell, String thirdCell, String... values) {
        List<XWPFTable> tables = doc.getTables();
        if (tableIndex < 0 || tableIndex >= tables.size()) {
            return "表序号越界";
        }
        XWPFTable table = tables.get(tableIndex);
        int target = -1;
        for (int r = 0; r < table.getRows().size(); r++) {
            List<XWPFTableCell> cells = table.getRow(r).getTableCells();
            if (cells.size() >= 3
                    && cellText(cells.get(0)).trim().equals(firstCell)
                    && cellText(cells.get(1)).trim().equals(secondCell)
                    && cellText(cells.get(2)).trim().equals(thirdCell)) {
                target = r;
                break;
            }
        }
        if (target < 0) {
            return "未找到行 " + firstCell + "/" + secondCell + "/" + thirdCell;
        }
        XWPFTableRow reference = table.getRow(target);
        XWPFTableRow created = table.insertNewTableRow(target + 1);
        for (int i = 0; i < reference.getTableCells().size(); i++) {
            created.addNewTableCell();
        }
        fillRow(created, reference, values);
        return "已插入外键 " + secondCell;
    }

    /** 已存在同一外键列时跳过，避免重复生成。 */
    private static String insertRowAfterCellsIfMissing(XWPFDocument doc, int tableIndex, String firstCell,
            String secondCell, String thirdCell, String... values) {
        List<XWPFTable> tables = doc.getTables();
        if (tableIndex >= 0 && tableIndex < tables.size()) {
            for (XWPFTableRow row : tables.get(tableIndex).getRows()) {
                List<XWPFTableCell> cells = row.getTableCells();
                if (cells.size() >= 3
                        && cellText(cells.get(0)).trim().equals(values[0])
                        && cellText(cells.get(1)).trim().equals(values[1])
                        && cellText(cells.get(2)).trim().equals(values[2])) {
                    return "已存在，跳过（" + values[1] + "/" + values[2] + "）";
                }
            }
        }
        return insertRowAfterCells(doc, tableIndex, firstCell, secondCell, thirdCell, values);
    }

    /** 用 values 填充新行，并从参考行复制段落/字体格式。 */
    private static void fillRow(XWPFTableRow created, XWPFTableRow reference, String... values) {
        List<XWPFTableCell> cells = created.getTableCells();
        List<XWPFTableCell> refCells = reference.getTableCells();
        for (int i = 0; i < cells.size(); i++) {
            String value = i < values.length ? values[i] : "";
            setCellText(cells.get(i), value);
            if (i < refCells.size()) {
                copyCellStyle(refCells.get(i), cells.get(i));
            }
        }
    }

    /** 按「首列文字」定位行，改写该行指定列的内容（找不到返回 0）。 */
    private static int setCellByFirstCell(XWPFDocument doc, int tableIndex, String firstCellText,
            int colIndex, String text) {
        List<XWPFTable> tables = doc.getTables();
        if (tableIndex < 0 || tableIndex >= tables.size()) {
            return 0;
        }
        XWPFTable table = tables.get(tableIndex);
        for (XWPFTableRow row : table.getRows()) {
            List<XWPFTableCell> cells = row.getTableCells();
            if (cells.isEmpty() || !cellText(cells.get(0)).trim().equals(firstCellText)) {
                continue;
            }
            if (colIndex >= cells.size()) {
                return 0;
            }
            setCellText(cells.get(colIndex), text);
            return 1;
        }
        return 0;
    }

    /** 按「行内任意单元格包含关键字」定位行，改写该行指定列的内容。 */
    private static int setCellByRowContains(XWPFDocument doc, int tableIndex, String containsText,
            int colIndex, String text) {
        List<XWPFTable> tables = doc.getTables();
        if (tableIndex < 0 || tableIndex >= tables.size()) {
            return 0;
        }
        for (XWPFTableRow row : tables.get(tableIndex).getRows()) {
            List<XWPFTableCell> cells = row.getTableCells();
            boolean hit = cells.stream().anyMatch(cell -> cellText(cell).contains(containsText));
            if (!hit) {
                continue;
            }
            if (colIndex < cells.size()) {
                setCellText(cells.get(colIndex), text);
                return 1;
            }
        }
        return 0;
    }

    /** 在「包含关键字的单元格」里追加一个新段落，用于补充说明而不改动原内容。 */
    private static int appendParagraphToCell(XWPFDocument doc, String containsText, String text) {
        for (XWPFTable table : doc.getTables()) {
            for (XWPFTableRow row : table.getRows()) {
                for (XWPFTableCell cell : row.getTableCells()) {
                    if (!cellText(cell).contains(containsText)) {
                        continue;
                    }
                    XWPFParagraph paragraph = cell.addParagraph();
                    paragraph.createRun().setText(text);
                    return 1;
                }
            }
        }
        return 0;
    }

    /** 复制单元格属性、首段段落属性与首个 run 的字体属性。 */
    private static void copyCellStyle(XWPFTableCell reference, XWPFTableCell target) {
        if (reference.getCTTc().isSetTcPr()) {
            target.getCTTc().setTcPr((CTTcPr) reference.getCTTc().getTcPr().copy());
        }
        if (reference.getParagraphs().isEmpty() || target.getParagraphs().isEmpty()) {
            return;
        }
        XWPFParagraph refParagraph = reference.getParagraphs().get(0);
        XWPFParagraph targetParagraph = target.getParagraphs().get(0);
        if (refParagraph.getCTP().isSetPPr()) {
            targetParagraph.getCTP().setPPr(
                    (CTPPr) refParagraph.getCTP().getPPr().copy());
        }
        List<XWPFRun> refRuns = refParagraph.getRuns();
        List<XWPFRun> targetRuns = targetParagraph.getRuns();
        if (!refRuns.isEmpty() && !targetRuns.isEmpty() && refRuns.get(0).getCTR().isSetRPr()) {
            targetRuns.get(0).getCTR().setRPr(
                    (CTRPr) refRuns.get(0).getCTR().getRPr().copy());
        }
    }

    /** 把单元格内容替换为指定文字（保留首个段落的首个 run 样式）。 */
    private static void setCellText(XWPFTableCell cell, String text) {
        List<XWPFParagraph> paragraphs = cell.getParagraphs();
        if (paragraphs.isEmpty()) {
            cell.setText(text);
            return;
        }
        XWPFParagraph first = paragraphs.get(0);
        for (int i = paragraphs.size() - 1; i >= 1; i--) {
            cell.removeParagraph(i);
        }
        List<XWPFRun> runs = first.getRuns();
        if (runs.isEmpty()) {
            first.createRun().setText(text);
            return;
        }
        for (int i = runs.size() - 1; i >= 1; i--) {
            first.removeRun(i);
        }
        runs.get(0).setText(text, 0);
    }

    private static String cellText(XWPFTableCell cell) {
        StringBuilder builder = new StringBuilder();
        for (XWPFParagraph paragraph : cell.getParagraphs()) {
            // xmlbeans 在复杂表格里偶发 disconnected 包装对象，跳过该段而不是中断整份文档。
            String text = safeText(paragraph);
            if (text != null && !text.isBlank()) {
                builder.append(text).append(' ');
            }
        }
        return builder.toString().trim();
    }

    // ------------------------------------------------------- DOM 遍历（结构分析）

    /** 文档正文里的全部 w:p 节点（含表格内部）。 */
    private static List<org.w3c.dom.Element> domParagraphs(XWPFDocument doc) {
        return domDescendants(doc.getDocument().getDomNode(), "p");
    }

    /**
     * 递归收集指定 localName 的元素。
     * xmlbeans 的 DOM 实现不支持 getElementsByTagNameNS（会抛 DomLevel3NotImplemented），因此手动遍历。
     */
    private static List<org.w3c.dom.Element> domDescendants(org.w3c.dom.Node root, String localName) {
        List<org.w3c.dom.Element> result = new ArrayList<>();
        collectDescendants(root, localName, result);
        return result;
    }

    private static void collectDescendants(org.w3c.dom.Node node, String localName,
            List<org.w3c.dom.Element> out) {
        for (org.w3c.dom.Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof org.w3c.dom.Element element && localName.equals(element.getLocalName())) {
                out.add(element);
            }
            collectDescendants(child, localName, out);
        }
    }

    private static String trim(String text) {
        String value = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        return value.length() > 150 ? value.substring(0, 150) + "..." : value;
    }
}
