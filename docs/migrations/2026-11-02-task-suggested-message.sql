-- 任务完成时保存用户当时看到的建议话术，便于完成后回看。
-- 只影响跟进任务详情，不改变任务状态机。
ALTER TABLE follow_up_tasks
    ADD COLUMN suggested_message VARCHAR(1024) NULL AFTER note;
