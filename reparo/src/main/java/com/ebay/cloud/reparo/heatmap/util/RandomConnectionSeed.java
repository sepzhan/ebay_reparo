package com.ebay.cloud.reparo.heatmap.util;

import java.util.Random;

public class RandomConnectionSeed {

	/***
	 * random return 0-4 based on current time
	 * @return
	 */
	public static int seedNum(){
		Random random = new Random(System.currentTimeMillis());
		int seed = random.nextInt() % 5;
		if(seed < 0){
			seed = (-1) * seed;
		}
		return seed;
	}
}
