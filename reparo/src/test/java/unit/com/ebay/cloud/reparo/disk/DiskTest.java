package unit.com.ebay.cloud.reparo.disk;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static junit.framework.Assert.assertTrue;

import org.apache.commons.lang.StringUtils;
import org.junit.Test;

public class DiskTest {

	private String path = "/disk.check.resp";
	
	@Test
	public void testError(){
		try {
			path = DiskTest.class.getResource(path).getPath();
			File file = new File(path);
			Long size = file.length();
			byte[] readBuffer = new byte[size.intValue()];
			FileInputStream fStream = new FileInputStream(file);
			fStream.read(readBuffer);
			String result = new String(readBuffer);
			boolean isError = result.contains("\"disk_error\":true");
			assertTrue(isError);
			Pattern pattern = Pattern.compile("\"disk_error_detail\":(\\[.*?\\],)", Pattern.DOTALL);
	        Matcher m = pattern.matcher(result);
	        String errorMessage = "";
	        while (m.find()) {
               errorMessage = m.group(1);
               errorMessage = errorMessage.substring(0,errorMessage.length()-1);
            }
	        assertTrue(StringUtils.isNotBlank(errorMessage));
		} catch (IOException e) {
			e.printStackTrace();
		}
	}
	
}
