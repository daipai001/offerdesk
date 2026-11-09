package com.offerdesk.common.storage;

import java.io.InputStream;
import org.springframework.core.io.Resource;

/**
 * 文件存储抽象：业务层只关心相对 key，本地磁盘和阿里云 OSS 各自实现。
 *
 * <p>key 由业务侧生成（例如头像文件名、{@code userId/uuid.pdf}），实现负责加分类前缀。
 * 头像等公开对象通过 {@link #url(String)} 返回可访问地址；简历、导出等私有对象只通过
 * 后端流式读取，不暴露公网 URL。</p>
 */
public interface FileStorage {

    /**
     * 写入对象。返回公开对象的 URL；私有对象返回 key（调用方一般忽略）。
     *
     * @param key         相对 key
     * @param input       内容流，由调用方负责关闭
     * @param size        字节数
     * @param contentType MIME 类型，可为空
     */
    String put(String key, InputStream input, long size, String contentType);

    /** 打开对象流，由调用方关闭。 */
    InputStream open(String key);

    /** 作为 Spring MVC 响应资源返回。 */
    Resource resource(String key);

    /** 对象字节数。 */
    long size(String key);

    /** 对象是否存在。 */
    boolean exists(String key);

    /** 删除单个对象；对象不存在不报错。 */
    void delete(String key);

    /**
     * 删除前缀下的对象。头像使用扁平前缀（如 {@code 58-}），
     * 简历/导出使用目录前缀（如 {@code 58/}）。
     */
    void deletePrefix(String prefix);

    /** 公开对象的 URL；私有存储返回 key。 */
    String url(String key);

    /** 从公开 URL 反解出 key；不是本存储管理的 URL 返回 null。 */
    String keyFromUrl(String url);

    /** 是否远程对象存储。 */
    boolean remote();
}
