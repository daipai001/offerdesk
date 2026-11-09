package com.offerdesk.user.support.ai;

/**
 * AI 未配置、调用失败或输出不可解析时抛出。
 * 调用方据此降级到规则引擎，或返回 50301 提示用户稍后重试。
 */
public class AiUnavailableException extends RuntimeException {

    public AiUnavailableException(String message) {
        super(message);
    }
}
