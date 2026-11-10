package com.offerdesk.module.admin.admins.service;

import com.offerdesk.module.admin.admins.domain.dto.AdminCreateRequest;
import com.offerdesk.module.admin.admins.domain.dto.AdminUpdateRequest;
import com.offerdesk.module.admin.admins.domain.vo.AdminUserVO;
import com.offerdesk.module.admin.admins.domain.vo.RoleListVO;

public interface AdminAccountService {

    RoleListVO roles();
    AdminUserVO create(AdminCreateRequest request, String ip);
    AdminUserVO update(long id, AdminUpdateRequest request, String ip);
    AdminUserVO resetPassword(long id, String password, String ip);
    AdminUserVO resetMfa(long id, String ip);
    AdminUserVO delete(long id, String ip);
}
