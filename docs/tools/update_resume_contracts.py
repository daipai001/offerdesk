from __future__ import annotations

import os
from pathlib import Path
import shutil

from docx import Document
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches, Pt


ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = Path(os.environ.get("TEMP", str(ROOT))) / "offerdesk-docx-update"
OUT_DIR.mkdir(parents=True, exist_ok=True)


def find_heading(doc: Document, prefix: str, contains: str):
    for paragraph in doc.paragraphs:
        text = paragraph.text.strip()
        if paragraph.style.name.startswith("Heading") and text.startswith(prefix) and contains in text:
            return paragraph
    raise RuntimeError(f"Heading not found: {prefix} {contains}")


def insert_before(anchor, element):
    anchor._p.addprevious(element)


def add_before(doc: Document, anchor, text: str = "", style: str | None = None):
    paragraph = doc.add_paragraph(style=style) if style else doc.add_paragraph()
    if text:
        paragraph.add_run(text)
    insert_before(anchor, paragraph._p)
    return paragraph


def add_table_before(doc: Document, anchor, headers: list[str], rows: list[list[str]], widths=None):
    table = doc.add_table(rows=1, cols=len(headers))
    table.style = "Table Grid"
    table.autofit = True
    for index, value in enumerate(headers):
        cell = table.rows[0].cells[index]
        cell.text = value
        for run in cell.paragraphs[0].runs:
            run.bold = True
        if widths:
            cell.width = Inches(widths[index])
    tr_pr = table.rows[0]._tr.get_or_add_trPr()
    repeat = OxmlElement("w:tblHeader")
    repeat.set(qn("w:val"), "true")
    tr_pr.append(repeat)
    for values in rows:
        row = table.add_row()
        for index, value in enumerate(values):
            row.cells[index].text = value
            if widths:
                row.cells[index].width = Inches(widths[index])
    insert_before(anchor, table._tbl)
    add_before(doc, anchor, "")
    return table


def append_row(table, values: list[str]):
    row = table.add_row()
    for index, value in enumerate(values):
        row.cells[index].text = value
    return row


def add_code_before(doc: Document, anchor, lines: list[str]):
    for line in lines:
        paragraph = doc.add_paragraph()
        run = paragraph.add_run(line)
        run.font.name = "Consolas"
        run._element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")
        run.font.size = Pt(9)
        paragraph.paragraph_format.space_after = Pt(0)
        paragraph.paragraph_format.line_spacing = 1.0
        insert_before(anchor, paragraph._p)


def update_interface_doc():
    source = ROOT / "OfferDesk-接口文档-v1.8(1).docx"
    doc = Document(source)
    output = OUT_DIR / "OfferDesk-接口文档-v1.8.1.docx"
    if any(paragraph.text.strip() == "POST /resume/imports（P1）" for paragraph in doc.paragraphs):
        shutil.copyfile(source, output)
        return output

    for paragraph in doc.paragraphs:
        if "对应 schema：v1.8 / OpenAPI 1.8.0" in paragraph.text:
            paragraph.text = paragraph.text.replace("v1.8　|", "v1.8.1　|").replace(
                "schema：v1.8 / OpenAPI 1.8.0", "schema：v1.8.1 / OpenAPI 1.8.1"
            )
            break

    version_table = doc.tables[0]
    append_row(
        version_table,
        [
            "v1.8.1",
            "2026-10-22",
            "增补简历文件导入、解析确认和岗位定制优化接口，并补齐文件生命周期与版本生成规则",
        ],
    )
    error_table = doc.tables[5]
    for row in [
        ["41001", "410", "资源已过期", "重新创建导入任务或重新上传文件"],
        ["41301", "413", "上传文件超过大小限制", "提示 10 MB 上限并要求重新选择文件"],
        ["42202", "422", "文件类型不支持或文件内容无法识别", "提示支持 PDF / DOCX / TXT"],
        ["50302", "503", "简历解析队列暂不可用", "保留原文件并允许稍后重试或切换规则模式"],
    ]:
        append_row(error_table, row)

    anchor = find_heading(doc, "5", "匹配与报告")
    widths = [1.08, 1.03, 0.55, 3.34]

    add_before(doc, anchor, "POST /resume/imports（P1）", "Heading 2")
    add_before(
        doc,
        anchor,
        "用途：上传 PDF、DOCX 或 TXT 简历并创建异步解析任务。原文件进入私有对象存储，接口只返回任务状态；解析结果先作为候选条目，不直接覆盖当前简历版本。　|　鉴权：Bearer 必需",
    )
    add_before(doc, anchor, "请求字段")
    add_table_before(
        doc,
        anchor,
        ["字段", "类型", "必填", "说明"],
        [
            ["file", "binary", "是", "PDF / DOCX / TXT；单文件不超过 10 MB，服务端同时校验扩展名、MIME 与文件签名"],
            ["agreement_version", "string", "是", "用户已同意的简历解析与数据使用说明版本"],
        ],
        widths,
    )
    add_before(doc, anchor, "响应示例（202 Accepted）")
    add_before(
        doc,
        anchor,
        '{ "code": 0, "data": { "id": "imp_71", "status": "PARSING", "progress": 5, "expires_at": "2026-10-23T10:30:00Z" } }',
    )
    add_before(
        doc,
        anchor,
        "错误：40001 缺少文件或协议版本；41301 文件超过大小限制；42202 文件类型不支持；50302 解析队列暂不可用。",
    )

    add_before(doc, anchor, "GET /resume/imports/{id}（P1）", "Heading 2")
    add_before(
        doc,
        anchor,
        "用途：轮询简历导入、解析、确认或过期状态；status=REVIEW_REQUIRED 时返回候选条目与置信度，客户端必须让用户确认后再调用确认接口。　|　鉴权：Bearer 必需",
    )
    add_before(doc, anchor, "响应示例")
    add_before(
        doc,
        anchor,
        '{ "code": 0, "data": { "id": "imp_71", "status": "REVIEW_REQUIRED", "progress": 100, "file": { "original_name": "resume.pdf", "mime_type": "application/pdf", "file_size": 286720, "checksum": "sha256:..." }, "items": [ { "category": "PROJECT", "title": "订单中心异步化改造", "content": "RabbitMQ 解耦下单与库存扣减", "metrics": "峰值 3000 QPS", "evidence_text": "峰值 3000 QPS", "confidence": 0.94 } ], "confirmed_version_id": null, "expires_at": "2026-10-23T10:30:00Z" } }',
    )
    add_before(doc, anchor, "错误：40401 任务不存在或不属于当前用户；41001 文件已过期。")

    add_before(doc, anchor, "DELETE /resume/imports/{id}（P1）", "Heading 2")
    add_before(
        doc,
        anchor,
        "用途：删除尚未确认的简历原文件与派生文本，立即清理私有对象存储 key。已确认的导入需通过删除能力条目或简历版本处理。　|　鉴权：Bearer 必需",
    )
    add_before(doc, anchor, '响应示例：{ "code": 0, "data": { "deleted": true } }')
    add_before(doc, anchor, "错误：40401 任务不存在；40901 已确认，不能删除原文件记录。")

    add_before(doc, anchor, "POST /resume/imports/{id}/confirm（P1）", "Heading 2")
    add_before(
        doc,
        anchor,
        "用途：确认用户修正后的候选条目，原子创建 resume_items 与 resume_versions，并返回新版本。确认成功后清理原文件与派生文本 key，保留必要元数据和版本关联。　|　鉴权：Bearer 必需",
    )
    add_before(doc, anchor, "请求字段")
    add_table_before(
        doc,
        anchor,
        ["字段", "类型", "必填", "说明"],
        [
            ["version_name", "string", "是", "≤ 32 字，用户内唯一；如“通用版 · 后端方向”"],
            ["items", "array", "是", "至少 1 条已确认的 ResumeItemInput；候选原文见 evidence_text"],
            ["set_default", "boolean", "否", "是否设为默认版本，默认 true"],
        ],
        widths,
    )
    add_before(doc, anchor, "响应示例")
    add_before(
        doc,
        anchor,
        '{ "code": 0, "data": { "id": "rv_8", "name": "通用版 · 后端方向", "is_default": true, "item_count": 4, "created_at": "2026-10-22T10:32:00Z" } }',
    )
    add_before(doc, anchor, "错误：40001 条目为空；40401 导入任务不存在；40901 任务已确认；40902 版本名重复。")

    add_before(doc, anchor, "POST /resume/optimizations（P1）", "Heading 2")
    add_before(
        doc,
        anchor,
        "用途：基于指定岗位、匹配报告和来源简历版本创建优化任务。服务端只生成带证据的单条改写建议，不生成整份简历。　|　鉴权：Bearer 必需",
    )
    add_before(doc, anchor, "请求字段")
    add_table_before(
        doc,
        anchor,
        ["字段", "类型", "必填", "说明"],
        [
            ["job_id", "string", "是", "目标岗位"],
            ["report_id", "string", "否", "为空时取该岗位与来源简历版本的最新报告；非空时必须同岗位、同用户"],
            ["source_resume_version_id", "string", "是", "优化所基于的不可变简历版本"],
            ["engine", "enum", "否", "AUTO / LLM / RULE，默认 AUTO；降级结果必须标记 engine=RULE"],
        ],
        widths,
    )
    add_before(doc, anchor, "响应示例（202 Accepted）")
    add_before(
        doc,
        anchor,
        '{ "code": 0, "data": { "id": "opt_31", "job_id": "9031", "source_resume_version_id": "rv_8", "status": "PENDING", "progress": 0, "suggestions": [] } }',
    )
    add_before(doc, anchor, "错误：40401 岗位、报告或版本不存在；40903 报告与来源版本不匹配。")

    add_before(doc, anchor, "GET /resume/optimizations/{id}（P1）", "Heading 2")
    add_before(
        doc,
        anchor,
        "用途：查询岗位定制建议、证据引用和采用状态。每条建议必须包含 resume_item_id、rationale 与 proposed；没有证据时不得生成建议。　|　鉴权：Bearer 必需",
    )
    add_before(doc, anchor, "READY 响应示例")
    add_before(
        doc,
        anchor,
        '{ "code": 0, "data": { "id": "opt_31", "status": "READY", "suggestions": [ { "id": "s1", "resume_item_id": "ri_12", "requirement_id": "r3", "original": "熟悉 RabbitMQ", "proposed": "通过 RabbitMQ 解耦下单与库存扣减，峰值 3000 QPS；补充重复消费零事故。", "rationale": "目标岗位要求消息幂等与顺序性", "evidence_item_ids": ["ri_12"] } ] } }',
    )
    add_before(doc, anchor, "错误：40401 任务不存在；40901 任务仍在生成中。")

    add_before(doc, anchor, "POST /resume/optimizations/{id}/accept（P1）", "Heading 2")
    add_before(
        doc,
        anchor,
        "用途：接受选中的有证据建议，从来源版本生成独立目标版本。服务端不得将未选建议写入；不得自动生成或发布整份简历文件。　|　鉴权：Bearer 必需",
    )
    add_before(doc, anchor, "请求字段")
    add_table_before(
        doc,
        anchor,
        ["字段", "类型", "必填", "说明"],
        [
            ["target_version_name", "string", "是", "≤ 32 字，用户内唯一；如“字节跳动 · 后端定制版”"],
            ["selected_suggestion_ids", "array", "是", "至少 1 条且必须属于当前优化任务"],
            ["set_default", "boolean", "否", "是否设为默认版本，默认 false"],
        ],
        widths,
    )
    add_before(
        doc,
        anchor,
        '响应示例：{ "code": 0, "data": { "id": "rv_9", "name": "字节跳动 · 后端定制版", "is_default": false, "item_count": 4 } }',
    )
    add_before(
        doc,
        anchor,
        "事务规则：校验任务 READY → 校验建议归属 → 基于来源版本快照应用已选改写 → 创建目标 resume_versions → 更新 resume_optimizations.status=ACCEPTED 与 target_resume_version_id。原版本、历史报告和投递记录保持不变。",
    )
    add_before(doc, anchor, "错误：40001 未选择建议；40401 任务不存在；40901 任务状态不可接受；40902 目标版本名重复。")
    add_before(doc, anchor, "")

    doc.save(output)
    return output


def insert_db_sections(doc: Document):
    anchor = find_heading(doc, "5", "枚举与状态")
    widths = [1.15, 1.05, 0.55, 0.78, 2.47]

    add_before(doc, anchor, "4.20　resume_imports", "Heading 2")
    add_before(
        doc,
        anchor,
        "简历文件导入与异步解析。原文件进入私有对象存储；数据库保存元数据、解析状态和候选结构。用户确认后再生成 resume_items 与 resume_versions，未确认内容不参与匹配。",
    )
    add_table_before(
        doc,
        anchor,
        ["字段", "类型", "可空", "默认", "说明"],
        [
            ["id", "BIGINT UNSIGNED", "否", "自增", "主键"],
            ["user_id", "BIGINT UNSIGNED", "否", "—", "所属用户"],
            ["original_name", "VARCHAR(255)", "否", "—", "原始文件名"],
            ["mime_type", "VARCHAR(128)", "否", "—", "服务端识别后的 MIME"],
            ["file_size", "BIGINT UNSIGNED", "否", "—", "字节数，上传上限 10 MB"],
            ["checksum", "CHAR(64)", "否", "—", "SHA-256，用于查重和完整性校验"],
            ["storage_key", "VARCHAR(512)", "否", "—", "私有对象存储中的原文件 key"],
            ["raw_text_key", "VARCHAR(512)", "是", "NULL", "加密派生文本 key；确认或过期后清理"],
            ["agreement_version", "VARCHAR(32)", "否", "—", "简历解析授权说明版本"],
            ["status", "VARCHAR(20)", "否", "UPLOADED", "UPLOADED / PARSING / REVIEW_REQUIRED / CONFIRMED / FAILED / EXPIRED"],
            ["progress", "TINYINT UNSIGNED", "否", "0", "0–100"],
            ["parsed_snapshot", "JSON", "是", "NULL", "候选项目、经历、技能与置信度"],
            ["error_code", "VARCHAR(32)", "是", "NULL", "解析失败分类"],
            ["confirmed_version_id", "BIGINT UNSIGNED", "是", "NULL", "确认后生成的简历版本"],
            ["expires_at", "DATETIME(3)", "否", "—", "原文件与派生文本的最晚清理时间"],
            ["created_at", "DATETIME(3)", "否", "CURRENT_TIMESTAMP(3)", "创建时间"],
            ["updated_at", "DATETIME(3)", "否", "CURRENT_TIMESTAMP(3)", "更新时间"],
            ["confirmed_at", "DATETIME(3)", "是", "NULL", "确认时间"],
            ["deleted_at", "DATETIME(3)", "是", "NULL", "软删时间"],
        ],
        widths,
    )
    add_before(
        doc,
        anchor,
        "索引与约束：主键 (id)；唯一 uk_id_user (id, user_id)；索引 idx_user_status_time、idx_user_checksum、idx_expiry；progress 必须在 0–100；confirmed_version_id 与 user_id 通过复合外键指向 resume_versions。",
    )

    add_before(doc, anchor, "4.21　resume_optimizations", "Heading 2")
    add_before(
        doc,
        anchor,
        "岗位定制优化记录。保存目标岗位、匹配报告、来源版本、带证据的改写建议、用户选择和目标版本。接受建议时只创建新的简历版本，不修改来源版本。",
    )
    add_table_before(
        doc,
        anchor,
        ["字段", "类型", "可空", "默认", "说明"],
        [
            ["id", "BIGINT UNSIGNED", "否", "自增", "主键"],
            ["user_id", "BIGINT UNSIGNED", "否", "—", "所属用户"],
            ["job_id", "BIGINT UNSIGNED", "否", "—", "目标岗位"],
            ["report_id", "BIGINT UNSIGNED", "否", "—", "优化所依据的匹配报告；创建时解析最新报告并固化"],
            ["source_resume_version_id", "BIGINT UNSIGNED", "否", "—", "来源简历版本"],
            ["target_resume_version_id", "BIGINT UNSIGNED", "是", "NULL", "接受建议后生成的新版本"],
            ["status", "VARCHAR(16)", "否", "PENDING", "PENDING / READY / ACCEPTED / DISCARDED / FAILED"],
            ["progress", "TINYINT UNSIGNED", "否", "0", "0–100"],
            ["suggestions", "JSON", "否", "—", "带 resume_item_id、rationale 与 evidence_item_ids 的建议"],
            ["selected_suggestion_ids", "JSON", "是", "NULL", "用户接受的建议 id"],
            ["input_snapshot", "JSON", "否", "—", "岗位、报告、来源版本和规则版本快照"],
            ["engine", "VARCHAR(8)", "否", "—", "LLM / RULE"],
            ["engine_version", "VARCHAR(16)", "否", "—", "引擎版本"],
            ["error_code", "VARCHAR(32)", "是", "NULL", "失败分类"],
            ["created_at", "DATETIME(3)", "否", "CURRENT_TIMESTAMP(3)", "创建时间"],
            ["updated_at", "DATETIME(3)", "否", "CURRENT_TIMESTAMP(3)", "更新时间"],
            ["accepted_at", "DATETIME(3)", "是", "NULL", "接受建议并创建目标版本的时间"],
        ],
        widths,
    )
    add_before(
        doc,
        anchor,
        "索引与约束：主键 (id)；唯一 uk_id_user (id, user_id)；索引 idx_user_created、idx_user_job_time、idx_job_user_time、idx_report_job_user、idx_source_version_user、idx_target_version_user；status=ACCEPTED 时必须存在 target_resume_version_id；report_id 与 job_id、user_id 组成三元复合外键，来源与目标版本均使用 (id, user_id) 复合外键。",
    )


def update_database_doc():
    source = ROOT / "OfferDesk-数据库设计文档-v1.8(1).docx"
    doc = Document(source)
    output = OUT_DIR / "OfferDesk-数据库设计文档-v1.8.1.docx"
    if any(paragraph.text.strip() == "4.20　resume_imports" for paragraph in doc.paragraphs):
        shutil.copyfile(source, output)
        return output

    for paragraph in doc.paragraphs:
        if paragraph.style.name.startswith("Heading") and "本版修订" in paragraph.text:
            paragraph.text = "0　本版修订（v1.7 → v1.8.1）"
            break

    revisions = doc.tables[0]
    append_row(
        revisions,
        [
            "21",
            "新增简历导入表和岗位优化表",
            "v1.8.1 增补整份简历解析、证据确认、岗位定制建议及目标版本追溯；需在目标 MySQL 8.0.16+ 实例执行迁移和跨用户校验",
        ],
    )

    table_list = doc.tables[1]
    append_row(table_list, ["resume_imports", "简历文件上传、解析任务、候选结构与确认版本", "P1", "千级"])
    append_row(table_list, ["resume_optimizations", "岗位定制建议、用户采用结果与目标简历版本", "P1", "万级"])

    relations = doc.tables[2]
    for row in [
        ["fk_import_user", "users.id", "user_id", "RESTRICT"],
        ["fk_import_version_user", "resume_versions.id, user_id", "confirmed_version_id, user_id", "RESTRICT"],
        ["fk_opt_user", "users.id", "user_id", "RESTRICT"],
        ["fk_opt_job_user", "jobs.id, user_id", "job_id, user_id", "RESTRICT"],
        ["fk_opt_report_job_user", "match_reports.id, job_id, user_id", "report_id, job_id, user_id", "RESTRICT"],
        ["fk_opt_source_version_user", "resume_versions.id, user_id", "source_resume_version_id, user_id", "RESTRICT"],
        ["fk_opt_target_version_user", "resume_versions.id, user_id", "target_resume_version_id, user_id", "RESTRICT"],
    ]:
        append_row(relations, row)

    constraints = doc.tables[28]
    user_isolation = doc.tables[29]
    retention = doc.tables[30]

    insert_db_sections(doc)

    # Insert the new table DDL immediately before the purge procedure.
    ddl_anchor = None
    for paragraph in doc.paragraphs:
        if paragraph.text.strip().startswith("CREATE PROCEDURE purge_user"):
            ddl_anchor = paragraph
            break
    if ddl_anchor is None:
        raise RuntimeError("purge_user procedure paragraph not found")
    ddl_lines = [
        "-- 6b resume_imports（P1：简历文件上传、异步解析与人工确认）",
        "CREATE TABLE resume_imports (",
        "  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,",
        "  user_id BIGINT UNSIGNED NOT NULL,",
        "  original_name VARCHAR(255) NOT NULL,",
        "  mime_type VARCHAR(128) NOT NULL,",
        "  file_size BIGINT UNSIGNED NOT NULL,",
        "  checksum CHAR(64) NOT NULL,",
        "  storage_key VARCHAR(512) NOT NULL,",
        "  raw_text_key VARCHAR(512) NULL,",
        "  agreement_version VARCHAR(32) NOT NULL,",
        "  status VARCHAR(20) NOT NULL DEFAULT 'UPLOADED',",
        "  progress TINYINT UNSIGNED NOT NULL DEFAULT 0,",
        "  parsed_snapshot JSON NULL,",
        "  error_code VARCHAR(32) NULL,",
        "  confirmed_version_id BIGINT UNSIGNED NULL,",
        "  expires_at DATETIME(3) NOT NULL,",
        "  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),",
        "  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),",
        "  confirmed_at DATETIME(3) NULL,",
        "  deleted_at DATETIME(3) NULL,",
        "  PRIMARY KEY (id),",
        "  UNIQUE KEY uk_id_user (id, user_id),",
        "  KEY idx_user_status_time (user_id, status, created_at DESC),",
        "  KEY idx_user_checksum (user_id, checksum),",
        "  KEY idx_expiry (status, expires_at),",
        "  KEY idx_confirmed_version_user (confirmed_version_id, user_id),",
        "  CONSTRAINT ck_resume_import_progress CHECK (progress <= 100),",
        "  CONSTRAINT ck_resume_import_status CHECK (status IN ('UPLOADED','PARSING','REVIEW_REQUIRED','CONFIRMED','FAILED','EXPIRED')),",
        "  CONSTRAINT fk_import_user FOREIGN KEY (user_id) REFERENCES users(id),",
        "  CONSTRAINT fk_import_version_user FOREIGN KEY (confirmed_version_id, user_id) REFERENCES resume_versions(id, user_id)",
        ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;",
        "",
        "-- 12b resume_optimizations（P1：岗位定制建议、采用结果与版本追溯）",
        "CREATE TABLE resume_optimizations (",
        "  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,",
        "  user_id BIGINT UNSIGNED NOT NULL,",
        "  job_id BIGINT UNSIGNED NOT NULL,",
        "  report_id BIGINT UNSIGNED NOT NULL,",
        "  source_resume_version_id BIGINT UNSIGNED NOT NULL,",
        "  target_resume_version_id BIGINT UNSIGNED NULL,",
        "  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',",
        "  progress TINYINT UNSIGNED NOT NULL DEFAULT 0,",
        "  suggestions JSON NOT NULL,",
        "  selected_suggestion_ids JSON NULL,",
        "  input_snapshot JSON NOT NULL,",
        "  engine VARCHAR(8) NOT NULL,",
        "  engine_version VARCHAR(16) NOT NULL,",
        "  error_code VARCHAR(32) NULL,",
        "  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),",
        "  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),",
        "  accepted_at DATETIME(3) NULL,",
        "  PRIMARY KEY (id),",
        "  UNIQUE KEY uk_id_user (id, user_id),",
        "  KEY idx_user_created (user_id, created_at DESC),",
        "  KEY idx_user_job_time (user_id, job_id, created_at DESC),",
        "  KEY idx_job_user_time (job_id, user_id, created_at DESC),",
        "  KEY idx_report_job_user (report_id, job_id, user_id),",
        "  KEY idx_source_version_user (source_resume_version_id, user_id),",
        "  KEY idx_target_version_user (target_resume_version_id, user_id),",
        "  CONSTRAINT ck_resume_optimization_progress CHECK (progress <= 100),",
        "  CONSTRAINT ck_resume_optimization_status CHECK (status IN ('PENDING','READY','ACCEPTED','DISCARDED','FAILED')),",
        "  CONSTRAINT ck_resume_optimization_target CHECK (status <> 'ACCEPTED' OR target_resume_version_id IS NOT NULL),",
        "  CONSTRAINT fk_opt_user FOREIGN KEY (user_id) REFERENCES users(id),",
        "  CONSTRAINT fk_opt_job_user FOREIGN KEY (job_id, user_id) REFERENCES jobs(id, user_id),",
        "  CONSTRAINT fk_opt_report_job_user FOREIGN KEY (report_id, job_id, user_id) REFERENCES match_reports(id, job_id, user_id),",
        "  CONSTRAINT fk_opt_source_version_user FOREIGN KEY (source_resume_version_id, user_id) REFERENCES resume_versions(id, user_id),",
        "  CONSTRAINT fk_opt_target_version_user FOREIGN KEY (target_resume_version_id, user_id) REFERENCES resume_versions(id, user_id)",
        ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;",
        "",
    ]
    add_code_before(doc, ddl_anchor, ddl_lines)

    # Keep the documented purge procedure in sync with the schema file.
    match_anchor = None
    for paragraph in doc.paragraphs:
        if paragraph.text.strip() == "DELETE FROM match_reports WHERE user_id = p_user_id;":
            match_anchor = paragraph
            break
    if match_anchor is None:
        raise RuntimeError("purge match_reports delete paragraph not found")
    add_code_before(
        doc,
        match_anchor,
        [
            "-- 先清理依赖报告、岗位和简历版本的优化与导入记录",
            "DELETE FROM resume_optimizations WHERE user_id = p_user_id;",
            "DELETE FROM resume_imports WHERE user_id = p_user_id;",
        ],
    )

    for row in [
        ["ck_resume_import_progress", "resume_imports.progress", "解析进度必须为 0–100"],
        ["ck_resume_optimization_target", "resume_optimizations", "ACCEPTED 时必须关联目标简历版本"],
        ["uk_id_user（新增表）", "resume_imports / resume_optimizations", "复合引用键保证导入与优化记录不能跨用户串联"],
    ]:
        append_row(constraints, row)

    for row in [
        [
            "简历导入 ↔ 确认版本",
            "fk_import_version_user (confirmed_version_id, user_id) → resume_versions(id, user_id)",
            "导入任务只能确认到自己名下的简历版本",
        ],
        [
            "岗位优化 ↔ 岗位",
            "fk_opt_job_user (job_id, user_id) → jobs(id, user_id)",
            "优化只能针对自己的岗位",
        ],
        [
            "岗位优化 ↔ 报告（同岗位）",
            "fk_opt_report_job_user (report_id, job_id, user_id) → match_reports(id, job_id, user_id)",
            "优化不能引用其他岗位或其他用户的报告",
        ],
        [
            "岗位优化 ↔ 来源/目标版本",
            "fk_opt_source_version_user、fk_opt_target_version_user",
            "来源版本和目标版本都必须属于当前用户",
        ],
    ]:
        append_row(user_isolation, row)

    append_row(
        retention,
        [
            "resume_imports 原文件与派生文本",
            "解析完成或确认后立即清理，最晚 expires_at（24 小时）",
            "业务事务先删除对象存储 key，再软删导入记录；定期清理任务扫描过期任务",
        ],
    )
    append_row(
        retention,
        [
            "resume_optimizations",
            "随用户数据保留；DISCARDED 只标记状态",
            "注销时先删除优化记录，再删除报告、岗位和简历版本",
        ],
    )

    # Add a concise operational note after the retention table.
    retention_note_anchor = None
    for paragraph in doc.paragraphs:
        if paragraph.text.strip().startswith("测算：单用户 1 年约 300 投递"):
            retention_note_anchor = paragraph
            break
    if retention_note_anchor is None:
        raise RuntimeError("retention paragraph not found")
    add_before(
        doc,
        retention_note_anchor,
        "简历原文件不在 MySQL 中保存正文。注销或导入过期时，应用层必须在事务提交前删除 storage_key 与 raw_text_key 对应的对象；数据库删除不能替代对象存储清理。",
    )

    doc.save(output)
    return output


if __name__ == "__main__":
    interface = update_interface_doc()
    database = update_database_doc()
    print(interface)
    print(database)
