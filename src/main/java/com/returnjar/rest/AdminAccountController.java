package com.returnjar.rest;

import com.returnjar.data.AccountRepository.AccountSummary;
import com.returnjar.service.AdminAccountService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminAccountController {
    private final AdminAccountService adminAccounts;

    public AdminAccountController(AdminAccountService adminAccounts) {
        this.adminAccounts = adminAccounts;
    }

    @GetMapping("/accounts")
    public List<AccountSummary> listAccounts(Authentication authentication) {
        return adminAccounts.listAccounts(authentication.getName());
    }
}
