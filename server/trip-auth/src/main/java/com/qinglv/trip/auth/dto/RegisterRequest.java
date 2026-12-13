package com.qinglv.trip.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterRequest {
    @NotBlank(message = "请输入邀请码")
    private String inviteCode;

    @NotBlank(message = "请输入用户名")
    @Size(min = 3, max = 32, message = "用户名长度需在 3-32 位之间")
    private String username;

    @NotBlank(message = "请输入密码")
    @Size(min = 6, max = 64, message = "密码长度需在 6-64 位之间")
    private String password;

    private String displayName;
}
