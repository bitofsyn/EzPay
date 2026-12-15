package com.example.ezpay.controller.user;

import com.example.ezpay.modules.demo.DemoGuard;

import com.example.ezpay.modules.user.api.dto.LoginHistoryInfo;
import com.example.ezpay.modules.user.api.dto.UserInfo;
import com.example.ezpay.modules.user.api.dto.UserUpdateRequest;
import com.example.ezpay.modules.user.api.facade.UserFacade;
import com.example.ezpay.shared.common.dto.CommonResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;


@RestController
@RequestMapping("/users")
public class UserController {

    private final UserFacade userFacade;
    private final DemoGuard demoGuard;

    public UserController(UserFacade userFacade, DemoGuard demoGuard) {
        this.userFacade = userFacade;
        this.demoGuard = demoGuard;
    }

    // 사용자 정보
    @GetMapping("/me")
    public ResponseEntity<CommonResponse<UserInfo>> getMyInfo(Authentication authentication) {
        if(authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new CommonResponse<>("error", null, "Authentication is null"));
        }

        // JWT에서 저장된 값(현재email)
        String email = ((UserDetails) authentication.getPrincipal()).getUsername();
        UserInfo userInfo = userFacade.getUserByEmail(email);

        return ResponseEntity.ok(new CommonResponse<>("success", userInfo, "사용자 정보 조회 성공 "));
    }

    // 특정 회원 조회
    @GetMapping("/{id}")
    public ResponseEntity<CommonResponse<UserInfo>> getUserById(@PathVariable Long id, Authentication authentication) {
        requireCurrentUser(id, authentication);
        UserInfo userInfo = userFacade.getUserById(id);
        return ResponseEntity.ok(new CommonResponse<>("success", userInfo, "회원 조회 성공"));
    }

    // 회원 수정
    @PutMapping("/{id}")
    public ResponseEntity<CommonResponse<UserInfo>> updateUser(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest request,
                                                                Authentication authentication) {
        requireCurrentUser(id, authentication);
        demoGuard.requireNotDemo(authentication.getName(), "둘러보기 계정은 회원 정보를 바꿀 수 없습니다.");
        UserInfo userInfo = userFacade.updateUser(id, request);
        CommonResponse<UserInfo> response = new CommonResponse<>(
                "success", userInfo, "User updated successfully"
        );
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    // 회원 탈퇴
    @DeleteMapping("/{id}")
    public ResponseEntity<CommonResponse<String>> deleteUser(@PathVariable Long id, Authentication authentication) {
        requireCurrentUser(id, authentication);
        demoGuard.requireNotDemo(authentication.getName(), "둘러보기 계정은 탈퇴할 수 없습니다.");
        userFacade.deleteUser(id);
        CommonResponse<String> response = new CommonResponse<>(
                "success", null, "User deleted successfully"
        );
        return ResponseEntity.ok(response);
    }

    // 로그인 기록 조회
    @GetMapping("/{id}/login-history")
    public ResponseEntity<CommonResponse<List<LoginHistoryInfo>>> getLoginHistory(@PathVariable Long id, Authentication authentication) {
        requireCurrentUser(id, authentication);
        List<LoginHistoryInfo> history = userFacade.getRecentLoginHistory(id, 10);
        return ResponseEntity.ok(new CommonResponse<>("success", history, "최근 로그인 기록 조회 성공"));
    }

    private void requireCurrentUser(Long requestedUserId, Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new org.springframework.security.access.AccessDeniedException("인증이 필요합니다.");
        }
        UserInfo currentUser = userFacade.getUserByEmail(authentication.getName());
        if (!currentUser.getUserId().equals(requestedUserId)) {
            throw new org.springframework.security.access.AccessDeniedException("다른 사용자의 정보에 접근할 수 없습니다.");
        }
    }
}
