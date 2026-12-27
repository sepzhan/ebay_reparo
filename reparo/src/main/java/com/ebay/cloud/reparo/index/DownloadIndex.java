package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.*;

public class DownloadIndex extends HttpServlet {

    private static final IndexManager s_indexManager = IndexManager.getInstance();
    private static final int BYTES_DOWNLOAD = 10*1024;

    protected void doOptions(HttpServletRequest request, HttpServletResponse response)
        throws ServletException, IOException {
        // Handle CORS preflight request
        response.setHeader("Access-Control-Allow-Origin", "*");
        response.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
        response.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
        response.setHeader("Access-Control-Max-Age", "3600");
        response.setStatus(HttpServletResponse.SC_OK);
    }

    protected void doGet(HttpServletRequest request, HttpServletResponse response)
        throws ServletException, IOException {

        if (!isAuthorized(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "SU permission is required for index operations.");
            return;
        }

        // Add CORS headers
        response.setHeader("Access-Control-Allow-Origin", "*");
        response.setHeader("Access-Control-Allow-Methods", "GET, OPTIONS");
        response.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
        response.setHeader("Access-Control-Max-Age", "3600");

        InputStream is = null;
        OutputStream os = null;
        try {
            String source = request.getParameter("source");
            String index = request.getParameter("index");
            if (index == null || source == null) {
                LOG.WARN(this, "Attempted to download without an source or index name.");
                PrintWriter out = response.getWriter();
                out.println("Attempted to download without a source or index name.");
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }

            response.setContentType("application/x-gzip");
            response.setHeader("Content-Disposition", "attachment;filename=" + index + ".gz");
            response.setStatus(HttpServletResponse.SC_OK);
            File f = s_indexManager.getPath(source, index, false, false);
            if (f == null || !f.exists()) {
                LOG.DEBUG(this, "Failure downloading index, not found.");
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return;
            }
 
            int read=0;
            byte[] bytes = new byte[BYTES_DOWNLOAD];
            is = new FileInputStream(f);
            os = response.getOutputStream();
            while ((read = is.read(bytes))!= -1) {
                os.write(bytes, 0, read);
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failed to download index.");
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        finally {
            try {
                if (is != null) {
                    is.close();
                }
            } catch (Exception ioe) {
                //ignore
            }

            try {
                if (os != null) {
                    os.flush();
                    os.close();
                }
            } catch (Exception ioe) {
                //ignore
            }
        }
    }

    private boolean isAuthorized(HttpServletRequest request) {
        String isSu = (String) request.getAttribute(LoginUtil.AUTH_ISSU);
        return "true".equalsIgnoreCase(isSu) || "1".equals(isSu)
                || StringUtils.isNotBlank(request.getHeader("X-EBAY-TF-AUTHORIZATION"));
    }
}
