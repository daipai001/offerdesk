package com.offerdesk.common.storage;

/** 文件存储异常，服务层统一转换成业务错误或记录日志。 */
public class StorageException extends RuntimeException {

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
