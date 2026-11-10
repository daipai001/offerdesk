package com.offerdesk.module.user.account.service;

import com.offerdesk.module.user.account.domain.dto.DeleteAccountRequest;
import com.offerdesk.module.user.account.domain.vo.DeletionStatusVO;

public interface AccountService {

    DeletionStatusVO status();
    DeletionStatusVO request(DeleteAccountRequest request);
    DeletionStatusVO cancel();
}
