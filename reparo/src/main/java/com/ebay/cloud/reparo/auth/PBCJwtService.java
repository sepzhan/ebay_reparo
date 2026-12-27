package com.ebay.cloud.reparo.auth;

import com.ebay.cloud.reparo.config.PaasContext;

public class PBCJwtService extends JwtService {
	public final static String ACCESS_ID = PaasContext.getProperty("networking.pbc.jwt.service.access.id",
			"a7f1edd6-b68d-11e8-992a-0b7152f69c1a"); // reparo
	public final static String SECRET_TOKEN = PaasContext.getProperty("networking.pbc.jwt.service.secret.token",
			"b3869066-b68d-11e8-9e89-c7528798bc3b");;

	private static class Instance {
		private static final JwtService INSTANCE = new PBCJwtService();
	}

	public static JwtService instance() {
		return Instance.INSTANCE;
	}

	public String generateToken() {
		return generateToken(ACCESS_ID, SECRET_TOKEN);
	}

	public static void main(String[] args) {
		System.out.println(PBCJwtService.instance().generateToken());
	}
}
