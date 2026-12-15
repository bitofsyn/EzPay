package com.example.ezpay.modules.demo;

import com.example.ezpay.repository.user.AccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * 여러 방문자가 함께 쓰는 체험 계정을 지킨다. 다음 방문자를 막을 수 있는 작업(회원 정보 수정·탈퇴,
 * 기본 체험 계좌 삭제)은 거절하고, 송금은 체험 계좌끼리만 허용해 실제 회원 데이터와 섞이지 않게 한다.
 */
@Component
@RequiredArgsConstructor
public class DemoGuard {

    private final AccountRepository accountRepository;

    public void requireNotDemo(String email, String message) {
        if (DemoAccounts.isDemoEmail(email)) {
            throw new AccessDeniedException(message);
        }
    }

    public void requireDeletableAccount(String email, Long accountId) {
        if (!DemoAccounts.isDemoEmail(email)) {
            return;
        }
        accountRepository.findById(accountId)
                .filter(account -> DemoAccounts.accountNumbers().contains(account.getAccountNumber()))
                .ifPresent(account -> {
                    throw new AccessDeniedException("둘러보기 계정의 기본 계좌는 삭제할 수 없습니다.");
                });
    }

    public void requireTransferAllowed(String senderEmail, Long toAccountId) {
        boolean senderIsDemo = DemoAccounts.isDemoEmail(senderEmail);
        boolean receiverIsDemo = toAccountId != null && accountRepository.findOwnerEmailByAccountId(toAccountId)
                .map(DemoAccounts::isDemoEmail)
                .orElse(false);
        if (senderIsDemo && !receiverIsDemo) {
            throw new AccessDeniedException("둘러보기 계정은 체험용 계좌(김민수·이서연 등)로만 송금할 수 있습니다.");
        }
        if (!senderIsDemo && receiverIsDemo) {
            throw new AccessDeniedException("체험용 계좌로는 송금할 수 없습니다.");
        }
    }
}
