package com.ebay.cloud.reparo.util;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Authenticator;
import java.net.HttpURLConnection;
import java.net.PasswordAuthentication;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;

/**
 * Login to eBay SSO and retrieve the necessary SSO cookie. 
 * To know more about SAML, see @http://en.wikipedia.org/wiki/SAML_2.0
 * @author menjiang
 */
public class LoginSSO {
    public static final String SAML_RESPONSE = "SAMLResponse";
    public static final String SAML_REQUEST = "SAMLRequest";
    public static final String RELAY_STATE = "RelayState";
    
    public static HttpsURLConnection openConnection(String urlString, 
        String httpMethod) throws Exception{
        URL url = new URL(urlString);
        HttpsURLConnection conn = (HttpsURLConnection)url.openConnection();
        conn.setRequestMethod(httpMethod);
        conn.setDoInput(true);
        conn.setDoOutput(true);
        conn.setUseCaches(false);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("Host", url.getHost());
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows; U; Windows NT 5.2; en-US; rv:1.9.1.8) Gecko/20100202 Firefox/3.5.8");
        conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        conn.setRequestProperty("Accept-Language", "en-us,en;q=0.5");
        conn.setRequestProperty("Accept-Encoding", "gzip,deflate");
        conn.setRequestProperty("Accept-Charset", "ISO-8859-1,utf-8;q=0.7,*;q=0.7");
        conn.setRequestProperty("Connection","Keep-Alive");     
        conn.setRequestProperty("Keep-Alive", "300");
        return conn;
    }
    
    private static String getContent(BufferedReader reader) {
        StringBuffer sb = new StringBuffer();
        String line = null;
        try {
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        return sb.toString();
    }
    
    private static void writeToConnection(String data, HttpsURLConnection conn) throws IOException{
        OutputStreamWriter wr = new OutputStreamWriter(conn.getOutputStream());
        wr.write(data);
        wr.flush();
        wr.close();
    }
    
    private static String encode(String content) throws IOException{
        return URLEncoder.encode(content, "UTF-8");
    }
    
    /**
     * Use this method to get login connection
     * @param resourceUrl
     * @param username
     * @param password
     * @return
     */
    public static HttpsURLConnection loginSSOConnection(final String resourceUrl, 
        final String username, final String password) {
        HttpsURLConnection conn = null;
        HttpsURLConnection loginConn = null;
        HttpsURLConnection spConn = null;
        HttpsURLConnection idpStartconn = null;
        try {
            idpStartconn = openConnection(resourceUrl, "GET");
            Map<String, String> idpResult = getSAMLRequestParams(idpStartconn);
            String idpStartUrl = idpStartconn.getURL().toString();
            String data = "&" + encode("pf.username")+ "=" + encode(username) + "&" + encode("pf.pass") + "=" + encode(password);

            Authenticator.setDefault(new Authenticator() { 
                public PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication("corp\\"+username, password.toCharArray()); 
                }
            });
            
            conn = openConnection(PaasContext.getProperty("ebay.sso.idp.uri"), "POST");
            conn.setRequestProperty("Cookie", idpResult.get("Cookie"));
            conn.setRequestProperty("Referer", idpStartUrl); 
            conn.setInstanceFollowRedirects(false);

            String samlRequest = SAML_REQUEST+"="+ encode(idpResult.get(SAML_REQUEST))+"&"+RELAY_STATE+"="+encode(idpResult.get(RELAY_STATE));
            conn.setRequestProperty("Content-Length", samlRequest.getBytes().length + "");
            writeToConnection(samlRequest, conn);
            conn.connect();
            
            int returnCode = conn.getResponseCode();
            if(returnCode>=200 && returnCode<400){
                String location = conn.getHeaderField("Location");
                String cookie = getSetCookie(conn)+"eplogin=true;";
                conn.disconnect();
                conn = null;
                
                loginConn = openConnection(location, "POST");
                loginConn.setRequestProperty("Cookie", cookie);
                loginConn.setRequestProperty("Referer", idpStartUrl);
                writeToConnection(data, loginConn);
                loginConn.connect();
                
                int loginConnCode = loginConn.getResponseCode();
                if(loginConnCode>=200 && loginConnCode<400){
                    Map<String, String> result = getSAMLResponseParams(loginConn);
                    loginConn.disconnect();
                    loginConn = null;
                    spConn = openConnection(PaasContext.getProperty("ebay.sso.sp.uri"), "POST");
                    spConn.setInstanceFollowRedirects(false);
                    spConn.setRequestProperty("Cookie", result.get("Cookie"));
                    spConn.setRequestProperty("Referer", location); 
                    String spSamlRequest = SAML_RESPONSE+"="+ encode(result.get(SAML_RESPONSE))+"&"+RELAY_STATE+"="+encode(result.get(RELAY_STATE));
                    spConn.setRequestProperty("Content-Length", spSamlRequest.getBytes().length + "");
                    writeToConnection(spSamlRequest, spConn);
                    spConn.connect();
                    
                    int spCode = spConn.getResponseCode();
                    if(spCode >=200 && spCode<400){
                        String setCookie = getSetCookie(spConn);
                        spConn.disconnect();
                        spConn = null;
                        
                        HttpsURLConnection resultConn = openConnection(resourceUrl, "GET");
                        resultConn.setRequestProperty("Referer", location);
                        resultConn.setRequestProperty("Cookie", setCookie);
                        return resultConn;
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(LoginSSO.class, e, "Failure performing eBay SSO.");
        } finally {
            try {
                if (conn != null) {
                    conn.disconnect();
                }
            } catch (Exception ce) {
                //ignore
            }
            try {
                if (loginConn != null) {
                    loginConn.disconnect();
                }
            } catch (Exception ce) {
                //ignore
            }
            try {
                if (spConn != null) {
                    spConn.disconnect();
                }
            } catch (Exception ce) {
                //ignore
            }
            try {
                if (idpStartconn != null) {
                	idpStartconn.disconnect();
                }
            } catch (Exception ce) {
                //ignore
            }
        }
        return null;
    }
    
    public static String getSetCookie(HttpURLConnection conn){
        String cookie = "";
        List<String> cookieList = conn.getHeaderFields().get("Set-Cookie");
        if ( cookieList != null ){
            cookie = "";
            for ( String cookieItem : cookieList ){
                int index = cookieItem.indexOf(";");
                cookie += cookieItem.substring(0, index+1); 
            }
        }
        return cookie;
    }
    
    public static Map<String, String> getSAMLRequestParams(HttpsURLConnection conn){
        try {
            String content = getContent(new BufferedReader(new InputStreamReader(conn.getInputStream())));
            conn.disconnect();
            Pattern pattern = Pattern.compile("name=\""+SAML_REQUEST+"\".+?value=\"(.*?)\".*?name=\""+RELAY_STATE+"\".+?value=\"(.*?)\"");
            Matcher matcher = pattern.matcher(content);
            if(matcher.find()){
                Map<String, String> result = new HashMap<String, String>();
                result.put(SAML_REQUEST, matcher.group(1));
                result.put(RELAY_STATE,matcher.group(2));
                result.put("Cookie", getSetCookie(conn));
                return result;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
    
    public static Map<String, String> getSAMLResponseParams(HttpsURLConnection conn){
        try {
            String content = getContent(new BufferedReader(new InputStreamReader(conn.getInputStream())));
            conn.disconnect();
            Pattern pattern = Pattern.compile("name=\""+SAML_RESPONSE+"\".+?value=\"(.*?)\".*?name=\""+RELAY_STATE+"\".+?value=\"(.*?)\"");
            Matcher matcher = pattern.matcher(content);
            if(matcher.find()){
                Map<String, String> result = new HashMap<String, String>();
                result.put(SAML_RESPONSE, matcher.group(1));
                result.put(RELAY_STATE,matcher.group(2));
                result.put("Cookie", getSetCookie(conn));
                return result;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }
}
