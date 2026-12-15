package com.example.ezpay.modules.demo;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * 둘러보기용 체험 계정과 계좌의 고정 정의.
 *
 * 이메일은 메일을 받을 수 없는 예약 도메인(.invalid)을 써서 실제 회원과 겹치지 않게 하고,
 * 이 도메인 여부로 체험 계정을 식별한다. 계좌번호도 고정값이라 초기화할 때 같은 계좌를 되살린다.
 */
public final class DemoAccounts {

    public static final String EMAIL_DOMAIN = "@demo.ezpay.invalid";

    public static final DemoUser VISITOR = new DemoUser("visitor" + EMAIL_DOMAIN, "체험 사용자", "010-0000-1001");
    public static final DemoUser FRIEND = new DemoUser("minsu" + EMAIL_DOMAIN, "김민수", "010-0000-1002");
    public static final DemoUser LANDLORD = new DemoUser("seoyeon" + EMAIL_DOMAIN, "이서연", "010-0000-1003");
    public static final DemoUser EMPLOYER = new DemoUser("company" + EMAIL_DOMAIN, "이지컴퍼니", "010-0000-1004");

    public static final List<DemoUser> USERS = List.of(VISITOR, FRIEND, LANDLORD, EMPLOYER);

    public static final DemoAccount VISITOR_MAIN =
            new DemoAccount(VISITOR, "KB국민은행", "5600001001", true, new BigDecimal("1284500"));
    public static final DemoAccount VISITOR_SAVINGS =
            new DemoAccount(VISITOR, "카카오뱅크", "1300001001", false, new BigDecimal("350000"));
    public static final DemoAccount FRIEND_MAIN =
            new DemoAccount(FRIEND, "신한은행", "1200001002", true, new BigDecimal("820000"));
    public static final DemoAccount LANDLORD_MAIN =
            new DemoAccount(LANDLORD, "우리은행", "3400001003", true, new BigDecimal("5400000"));
    public static final DemoAccount EMPLOYER_MAIN =
            new DemoAccount(EMPLOYER, "기업은행", "9000001004", true, new BigDecimal("98000000"));

    public static final List<DemoAccount> ACCOUNTS =
            List.of(VISITOR_MAIN, VISITOR_SAVINGS, FRIEND_MAIN, LANDLORD_MAIN, EMPLOYER_MAIN);

    private DemoAccounts() {
    }

    public static boolean isDemoEmail(String email) {
        return email != null && email.toLowerCase(Locale.ROOT).endsWith(EMAIL_DOMAIN);
    }

    public static List<String> emails() {
        return USERS.stream().map(DemoUser::email).toList();
    }

    public static List<String> accountNumbers() {
        return ACCOUNTS.stream().map(DemoAccount::accountNumber).toList();
    }

    public record DemoUser(String email, String name, String phoneNumber) {
    }

    public record DemoAccount(DemoUser owner, String bankName, String accountNumber, boolean main, BigDecimal balance) {
    }
}
