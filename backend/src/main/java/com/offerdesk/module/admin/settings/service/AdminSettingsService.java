package com.offerdesk.module.admin.settings.service;

import com.offerdesk.module.admin.admins.domain.vo.AdminUserListVO;
import com.offerdesk.module.admin.settings.domain.dto.AdminSettingsPatch;
import com.offerdesk.module.admin.settings.domain.vo.AdminBackupVO;
import com.offerdesk.module.admin.settings.domain.vo.AdminSettingsVO;

public interface AdminSettingsService {

    AdminSettingsVO read();
    AdminSettingsVO patch(AdminSettingsPatch patch, String ip);
    AdminSettingsVO action(String action, String confirmText, String ip);
    AdminBackupVO backups();
    AdminBackupVO backupNow(String ip);
    AdminUserListVO listAdmins();
}
