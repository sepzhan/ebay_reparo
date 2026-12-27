package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.config.PaasContext;
import org.apache.commons.lang.StringUtils;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.StringTokenizer;

/**
 * Legacy Helper Code From Onboarding
 *
 */
public class FilerHelper {
	private static Set<String> supportedRegions;

	static {
		String[] colos = { "phx", "lvs", "slc" };
		Set<String> s = new HashSet<String>();
		for (String colo : colos) {
			s.add(colo);
		}
		supportedRegions = s;
	}

	public String getLatestPayloadFromFiler(String assetSerial, String region) {
		region = region.toLowerCase();
		List<String> directories = getMiniosDirectories(assetSerial, region);
		String yamlString = null;
		if (directories != null && directories.size() > 0) {
			String directory = directories.get(directories.size() - 1);
			if (!isValid(directory))
				return null;
			String yamlUrl = "http://";
            if (!StringUtils.isBlank(PaasContext.getProperty("installsvc.override.uri"))) {
                yamlUrl += PaasContext.getProperty("installsvc.override.uri");
            } else {
                yamlUrl += "installsvc.vip." + region + ".ebay.com";
            }
			yamlUrl += "/logs/minios-" + assetSerial + "/" + directory + "/facts.yaml";
			yamlString = getWebPage(yamlUrl);
		}
		return yamlString;
	}

	private boolean isValid(String date) {
		StringTokenizer st = new StringTokenizer(date, "-");
		int year = Integer.parseInt(st.nextToken());
		int month = Integer.parseInt(st.nextToken());
		int day = Integer.parseInt(st.nextToken());
		Calendar old = new GregorianCalendar();
		old.set(year, month - 1, day);
		Calendar curr = Calendar.getInstance();
		long diff = curr.getTimeInMillis() - old.getTimeInMillis();

		if (diff < 20 * 24 * 60 * 60 * 1000)
			return true;
		// TODO Auto-generated method stub
		return false;
	}

	public List<String> getMiniosDirectories(String serialNumber, String region) {

		List<String> directories = new ArrayList<String>();
		region = region.toLowerCase();
		BufferedReader br = null;
		if (supportedRegions.contains(region)) {
			InputStream is = null;
			try {
				String miniosLogsUrl = "http://installsvc.vip." + region
						+ ".ebay.com/logs/minios-" + serialNumber;
				URL url = new URL(miniosLogsUrl);
				is = url.openStream(); // throws an IOException
				br = new BufferedReader(
						new InputStreamReader(is));
				// BufferedReader br = new BufferedReader(new
				// InputStreamReader(is,"UTF-16"));
				// br = new BufferedReader(new InputStreamReader(is));

				String line;
				while ((line = br.readLine()) != null) {
					// System.out.println("line = " + line);
					int folderGifIndex = line.indexOf("valign");
					// System.out.println("folderGifIndex = " + folderGifIndex);
					if (folderGifIndex > 0) {
						// this line contains an href to a minios logs
						// directory. Extract it
						String hrefString = "<a href=\"";
						int hrefIndex = line.indexOf(hrefString);
						String substring = line.substring(hrefIndex
								+ hrefString.length());
						// System.out.println("substring = " + substring);
						int slashIndex = substring.indexOf('/');
						if (slashIndex > 0) {
							String dir = substring.substring(0, slashIndex);
							directories.add(dir);
						}
					}
				}
			} catch (FileNotFoundException fnfe) {
				// this OK. It means there is no minios log directory, so no
				// minios logs for this serial number
			} catch (MalformedURLException mue) {
				mue.printStackTrace();
			} catch (IOException ioe) {
				ioe.printStackTrace();
			} finally {
				if (is != null) {
					try {
						is.close();
					} catch (IOException ioe) {
						// nothing to see here
					}
				}
				
				if (br != null) {
					try {
						br.close();
					} catch (IOException ioe) {
						// nothing to see here
					}
				}
			}
		}
		return directories;
	}

	private String getWebPage(String urlString) {
		StringBuilder sb = new StringBuilder();
		InputStream is = null;
		BufferedReader br = null;
		try {
			URL url = new URL(urlString);
			is = url.openStream(); // throws an IOException
			br = new BufferedReader(new InputStreamReader(is));
			// BufferedReader br = new BufferedReader(new
			// InputStreamReader(is,"UTF-16"));

			String line;
			boolean firstLine = true;
			while ((line = br.readLine()) != null) {
				if (!firstLine) {
					sb.append("\n");
				}
				sb.append(line);
				firstLine = false;
			}
		} catch (FileNotFoundException fnfe) {
			// this OK. It means there is no minios log directory, so no minios
			// logs for this serial number
		} catch (MalformedURLException mue) {
			mue.printStackTrace();
		} catch (IOException ioe) {
			ioe.printStackTrace();
		} finally {
			if (is != null) {
				try {
					is.close();
				} catch (IOException ioe) {
					// nothing to see here
				}
			}
			if (br != null) {
				try {
					br.close();
				} catch (IOException ioe) {
					// nothing to see here
				}
			}
		}
		String result = sb.toString();
		return result;
	}
}
