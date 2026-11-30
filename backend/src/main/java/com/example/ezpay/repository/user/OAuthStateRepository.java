package com.example.ezpay.repository.user;
import com.example.ezpay.model.user.OAuthState;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface OAuthStateRepository extends JpaRepository<OAuthState, Long> {
    Optional<OAuthState> findByStateHash(String stateHash);
}
