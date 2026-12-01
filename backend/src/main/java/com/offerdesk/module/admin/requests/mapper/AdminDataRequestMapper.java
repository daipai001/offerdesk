package com.offerdesk.module.admin.requests.mapper;

import com.offerdesk.module.admin.requests.domain.entity.DeletionRowEntity;
import com.offerdesk.module.admin.requests.domain.entity.ExportRowEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 数据权利工单（exports / deletion_requests）的管理端写入与查询。
 *
 * <p>这两张表的完整列表接口属于 admin-requests 模块，本期只实现
 * 「按用户创建 / 查重 / 按用户回溯」三类语句，够用户模块用即可。
 */
@Mapper
public interface AdminDataRequestMapper {

    /** 进行中的导出工单 id；存在则不允许重复创建（防重复消耗导出资源）。 */
    @Select("SELECT id FROM exports WHERE user_id = #{userId} "
            + "AND status IN ('PENDING', 'RUNNING') LIMIT 1")
    Long findActiveExportId(@Param("userId") long userId);

    @Insert("INSERT INTO exports (user_id, scope, format, status, requested_by_admin_id) "
            + "VALUES (#{userId}, #{scope}, #{format}, #{status}, #{requestedByAdminId})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertExport(ExportRowEntity row);

    String EXPORT_SELECT = "SELECT e.id, e.user_id, u.nickname AS user_name, e.scope, e.format, e.status, "
            + "e.error_type, e.file_key, a.email AS requested_by_admin, e.created_at, e.expires_at, e.delivered_at "
            + "FROM exports e "
            + "LEFT JOIN users u ON u.id = e.user_id "
            + "LEFT JOIN admin_users a ON a.id = e.requested_by_admin_id ";

    @Select(EXPORT_SELECT + "WHERE e.id = #{id}")
    ExportRowEntity findExportById(@Param("id") long id);

    @Select(EXPORT_SELECT + "WHERE e.user_id = #{userId} ORDER BY e.created_at DESC, e.id DESC LIMIT #{limit}")
    List<ExportRowEntity> findExportsByUser(@Param("userId") long userId, @Param("limit") int limit);

    /** 冷静期/待清理中的删除工单 id；存在则不允许重复创建。 */
    @Select("SELECT id FROM deletion_requests WHERE user_id = #{userId} "
            + "AND status IN ('COOLING', 'PURGE_QUEUED') LIMIT 1")
    Long findActiveDeletionId(@Param("userId") long userId);

    /**
     * 显式写入 created_at：表上有 ck_del_purge_window 约束
     * （purge_at >= created_at + 7 天），若用库默认值时序会晚于应用侧 now 导致约束失败。
     */
    @Insert("INSERT INTO deletion_requests (user_id, status, reason, previous_user_status, "
            + "requested_by_admin_id, purge_at, created_at) "
            + "VALUES (#{userId}, #{status}, #{reason}, #{previousUserStatus}, "
            + "#{requestedByAdminId}, #{purgeAt}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertDeletion(DeletionRowEntity row);

    String DELETION_SELECT = "SELECT d.id, d.user_id, u.nickname AS user_name, d.status, d.reason, "
            + "d.previous_user_status, ra.email AS requested_by_admin, d.purge_at, "
            + "pa.email AS processed_by_admin, d.processed_at, d.created_at "
            + "FROM deletion_requests d "
            + "LEFT JOIN users u ON u.id = d.user_id "
            + "LEFT JOIN admin_users ra ON ra.id = d.requested_by_admin_id "
            + "LEFT JOIN admin_users pa ON pa.id = d.processed_by_admin_id ";

    @Select(DELETION_SELECT + "WHERE d.id = #{id}")
    DeletionRowEntity findDeletionById(@Param("id") long id);

    @Select(DELETION_SELECT + "WHERE d.user_id = #{userId} ORDER BY d.created_at DESC, d.id DESC LIMIT #{limit}")
    List<DeletionRowEntity> findDeletionsByUser(@Param("userId") long userId, @Param("limit") int limit);

    // ------------------------------------------------------------------
    // 数据工单模块（admin-requests）：分页、重试、交付、批准清理
    // ------------------------------------------------------------------

    /** 导出工单列表：可选状态筛选 + created_at 倒序游标分页。 */
    @Select("<script>"
            + EXPORT_SELECT
            + "WHERE 1 = 1 "
            + "<if test='status != null and status != \"\"'>AND e.status = #{status} </if>"
            + "<if test='cursorCreatedAt != null'>"
            + "AND (e.created_at &lt; #{cursorCreatedAt} OR (e.created_at = #{cursorCreatedAt} "
            + "AND e.id &lt; #{cursorId})) "
            + "</if>"
            + "ORDER BY e.created_at DESC, e.id DESC LIMIT #{limit}"
            + "</script>")
    List<ExportRowEntity> listExports(@Param("status") String status,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM exports e WHERE 1 = 1 "
            + "<if test='status != null and status != \"\"'>AND e.status = #{status} </if>"
            + "</script>")
    long countExports(@Param("status") String status);

    /** 删除工单列表：可选状态筛选 + created_at 倒序游标分页。 */
    @Select("<script>"
            + DELETION_SELECT
            + "WHERE 1 = 1 "
            + "<if test='status != null and status != \"\"'>AND d.status = #{status} </if>"
            + "<if test='cursorCreatedAt != null'>"
            + "AND (d.created_at &lt; #{cursorCreatedAt} OR (d.created_at = #{cursorCreatedAt} "
            + "AND d.id &lt; #{cursorId})) "
            + "</if>"
            + "ORDER BY d.created_at DESC, d.id DESC LIMIT #{limit}"
            + "</script>")
    List<DeletionRowEntity> listDeletions(@Param("status") String status,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") Long cursorId,
            @Param("limit") int limit);

    @Select("<script>SELECT COUNT(*) FROM deletion_requests d WHERE 1 = 1 "
            + "<if test='status != null and status != \"\"'>AND d.status = #{status} </if>"
            + "</script>")
    long countDeletions(@Param("status") String status);

    /**
     * 重试导出：只允许 FAILED / EXPIRED 重新排队，清空上一轮的文件与错误信息。
     * 返回 0 表示当前状态不允许重试。
     */
    @Update("UPDATE exports SET status = 'RUNNING', progress = 0, file_key = NULL, row_count = NULL, "
            + "error_type = NULL, expires_at = NULL, updated_at = CURRENT_TIMESTAMP(3) "
            + "WHERE id = #{id} AND status IN ('FAILED', 'EXPIRED')")
    int markExportRetry(@Param("id") long id);

    /**
     * 派发失败补偿：工单已提交为 RUNNING，但异步任务没投递出去（线程池拒绝、事件监听异常等）。
     * 回写 FAILED 让运营可以再次重试，避免工单永远停在 RUNNING。
     */
    @Update("UPDATE exports SET status = 'FAILED', progress = 0, error_type = #{errorType}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND status = 'RUNNING'")
    int markExportDispatchFailed(@Param("id") long id, @Param("errorType") String errorType);

    /** 标记交付：只有文件已生成（DONE）才能交付，避免交付一个空工单。 */
    @Update("UPDATE exports SET status = 'DELIVERED', delivered_at = #{deliveredAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND status = 'DONE'")
    int markExportDelivered(@Param("id") long id, @Param("deliveredAt") LocalDateTime deliveredAt);

    /** 批准清理：冷静期已结束的 COOLING 工单转入清理队列，实际删除由定时任务执行。 */
    @Update("UPDATE deletion_requests SET status = 'PURGE_QUEUED', "
            + "processed_by_admin_id = #{adminId}, processed_at = #{processedAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND status = 'COOLING'")
    int markDeletionApproved(@Param("id") long id, @Param("adminId") long adminId,
            @Param("processedAt") LocalDateTime processedAt);

    /**
     * 撤销注销：只允许冷静期中的工单撤销。
     * 已经批准（PURGE_QUEUED）的工单不再回退 —— 清理任务随时可能执行，撤销会让用户处于半清理状态。
     */
    @Update("UPDATE deletion_requests SET status = 'CANCELED', "
            + "processed_by_admin_id = #{adminId}, processed_at = #{processedAt}, "
            + "updated_at = CURRENT_TIMESTAMP(3) WHERE id = #{id} AND status = 'COOLING'")
    int markDeletionCanceled(@Param("id") long id, @Param("adminId") long adminId,
            @Param("processedAt") LocalDateTime processedAt);
}