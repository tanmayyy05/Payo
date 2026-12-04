package com.payo.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.payo.config.PayoProperties;
import com.payo.users.UserAccount;
import com.payo.users.UserRole;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

@Service
public class JwtService {

    private final byte[] secretBytes;
    private final long expirationSeconds;

    public JwtService(PayoProperties properties) {
        this.secretBytes = properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8);
        this.expirationSeconds = properties.getJwt().getExpirationSeconds();
    }

    public String issueToken(UserAccount user) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(expirationSeconds);
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(user.getId().toString())
                .claim("publicId", user.getPublicId())
                .claim("email", user.getEmailNormalized())
                .claim("role", user.getRole().name())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(exp))
                .build();

        try {
            SignedJWT signedJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            signedJwt.sign(new MACSigner(secretBytes));
            return signedJwt.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException("Failed to sign JWT", ex);
        }
    }

    public Optional<AuthenticatedUser> verifyToken(String token) {
        try {
            SignedJWT signedJwt = SignedJWT.parse(token);
            if (!signedJwt.verify(new MACVerifier(secretBytes))) {
                return Optional.empty();
            }
            JWTClaimsSet claims = signedJwt.getJWTClaimsSet();
            Date exp = claims.getExpirationTime();
            if (exp == null || exp.toInstant().isBefore(Instant.now())) {
                return Optional.empty();
            }
            UUID userId = UUID.fromString(claims.getSubject());
            String publicId = claims.getStringClaim("publicId");
            String email = claims.getStringClaim("email");
            UserRole role = UserRole.valueOf(claims.getStringClaim("role"));
            return Optional.of(new AuthenticatedUser(userId, publicId, email, role));
        } catch (ParseException | JOSEException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
