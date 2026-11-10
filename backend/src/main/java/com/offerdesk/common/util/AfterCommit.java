package com.offerdesk.common.util;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 事务提交后再执行。
 *
 * <p>导出是「先落工单、再投递异步生成」。若在事务内直接发布事件，
 * 消费线程可能先于提交启动，按 id 读不到工单就静默返回，导出永远不会生成。
 * 因此投递动作必须挂到 afterCommit。
 */
public final class AfterCommit {

    private AfterCommit() {
    }

    public static void run(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}