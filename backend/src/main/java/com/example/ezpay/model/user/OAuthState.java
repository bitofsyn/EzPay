package com.example.ezpay.model.user;

import com.example.ezpay.shared.common.enums.AuthProvider;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity @Table(name = "oauth_states") @Getter @Setter @NoArgsConstructor
public class OAuthState {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name="state_hash", nullable=false, unique=true, length=64) private String stateHash;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private AuthProvider provider;
    @Column(name="redirect_uri", nullable=false, length=500) private String redirectUri;
    @Column(name="expires_at", nullable=false) private Instant expiresAt;
    @Column(name="used_at") private Instant usedAt;
}
