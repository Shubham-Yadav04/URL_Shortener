package com.example.Url_Shortener.Repository;

import com.example.Url_Shortener.Modal.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken,String> {
 @Lock(LockModeType.PESSIMISTIC_WRITE)
 @Query("SELECT rt FROM RefreshToken rt JOIN FETCH rt.user WHERE rt.tokenHash = :tokenHash")
 RefreshToken findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

 @Query("SELECT rt FROM RefreshToken rt JOIN FETCH rt.user WHERE rt.tokenHash = :tokenHash")
 RefreshToken findByTokenHash(@Param("tokenHash") String tokenHash);

 @Query("SELECT rt FROM RefreshToken rt WHERE rt.familyId = :familyId AND rt.isRevoked = false")
 java.util.List<RefreshToken> findActiveByFamilyId(@Param("familyId") String familyId);

 @Query("SELECT rt FROM RefreshToken rt WHERE length(rt.tokenHash) > 64")
 java.util.List<RefreshToken> findLegacyRawTokens();
}
