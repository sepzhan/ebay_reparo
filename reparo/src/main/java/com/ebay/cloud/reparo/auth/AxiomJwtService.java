package com.ebay.cloud.reparo.auth;

import com.ebay.cloud.reparo.config.PaasContext;

public class AxiomJwtService extends JwtService {
	public final static String ACCESS_ID = PaasContext.getProperty("networking.axiom.jwt.service.access.id",
			"f07bf276-c124-11e8-8088-7bf52d5ab7e7"); // reparo
	public final static String SECRET_TOKEN = PaasContext.getProperty("networking.axiom.jwt.service.secret.token",
			"f5ffd0e6-c124-11e8-9af8-e758dc05ccc8");;

	private static class Instance {
		private static final JwtService INSTANCE = new AxiomJwtService();
	}

	public static JwtService instance() {
		return Instance.INSTANCE;
	}

	public String generateToken() {
		return generateToken(ACCESS_ID, SECRET_TOKEN);
	}

	public static void main(String[] args) {
		System.out.println(AxiomJwtService.instance().generateToken());
	}
}
