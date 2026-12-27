package com.ebay.cloud.reparo.auth;

import java.util.Date;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.time.DateFormatUtils;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public abstract class JwtService {
	public final static Integer NONCE_LENGTH = 8;

	public abstract String generateToken();

	public String generateToken(String accessId, String secretToken) {
		String nonce = RandomStringUtils.random(NONCE_LENGTH, true, true);
		String nonceEncoded = new String(Base64.encodeBase64(nonce.getBytes()));

		String timestamp = DateFormatUtils.formatUTC(new Date(), "yyyy-MM-dd'T'HH:mm:ss.SSS000ZZ");

		LOG.INFO(this, String.format("Generate token for %s with %s at %s", accessId, nonceEncoded, timestamp));

		Algorithm algorithm = Algorithm.HMAC256(secretToken);
		return JWT.create().withKeyId(accessId).withClaim("nonce", nonceEncoded).withClaim("ts", timestamp)
				.sign(algorithm);
	}
}
