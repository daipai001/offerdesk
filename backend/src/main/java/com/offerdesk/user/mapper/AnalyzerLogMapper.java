package com.offerdesk.user.mapper;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 解析分析日志（analyzer_logs）的写入与保留清理。
 *
 * <p>每次解析尝试写一行：引擎、成功与否、耗时、错误类型、重试序号、解析任务 ID、请求 ID。
 * 管理端「解析任务」页面从这里读数据；过期行由保留策略清理任务按 analyzerDays 删除。
 */
@Mapper
public interface AnalyzerLogMapper {

    @Insert("INSERT INTO analyzer_logs (user_id, target_type, target_id, mode, success, latency_ms, "
            + "tokens_in, tokens_out, error_type, parse_task_id, request_id, retry_count) "
            + "VALUES (#{userId}, 'JOB', #{jobId}, #{mode}, #{success}, #{latencyMs}, 0, 0, "
            + "#{errorType}, #{parseTaskId}, #{requestId}, #{retryCount})")
    int insert(@Param("userId") long userId,
            @Param("jobId") long jobId,
            @Param("mode") String mode,
            @Param("success") boolean success,
            @Param("latencyMs") int latencyMs,
            @Param("retryCount") int retryCount,
            @Param("parseTaskId") String parseTaskId,
            @Param("requestId") String requestId,
            @Param("errorType") String errorType);

    /** 同一岗位已尝试的次数，作为本条日志的 retry_count（0 表示首次解析）。 */
    @Select("SELECT COUNT(*) FROM analyzer_logs WHERE target_type = 'JOB' "
            + "AND target_id = #{jobId} AND user_id = #{userId}")
    int countAttempts(@Param("userId") long userId, @Param("jobId") long jobId);

    /** 保留策略清理：删除早于阈值的解析日志，单次最多 limit 行。 */
    @Delete("DELETE FROM analyzer_logs WHERE created_at < #{before} LIMIT #{limit}")
    int deleteOlderThan(@Param("before") LocalDateTime before, @Param("limit") int limit);
}