package integration.com.ebay.cloud.reparo.messaging.kafka;

import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class Utils {
	public static Boolean waitAndVerify(Callable<Boolean> callback, int waitTime) {
		int sleepTime = 0;
		while (sleepTime < waitTime) {
			try {
				if (callback.call()) {
					return true;
				}

				Thread.sleep(100);
				sleepTime += 100;
			} catch (InterruptedException e) {
				e.printStackTrace();
			} catch (Exception e) {
				e.printStackTrace();
			}
		}
		return false;
	}
}
