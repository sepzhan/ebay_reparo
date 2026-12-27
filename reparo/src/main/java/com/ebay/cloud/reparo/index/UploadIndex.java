package com.ebay.cloud.reparo.index;

import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.fileupload.FileItem;
import org.apache.commons.fileupload.FileItemFactory;
import org.apache.commons.fileupload.disk.DiskFileItemFactory;
import org.apache.commons.fileupload.servlet.ServletFileUpload;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.*;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

public class UploadIndex extends HttpServlet {

    private static final IndexManager s_indexManager = IndexManager.getInstance();

    protected void doPost(HttpServletRequest request, HttpServletResponse response) 
        throws ServletException, IOException {

        if (!isAuthorized(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "SU permission is required for index operations.");
            return;
        }

        boolean isMultipart = ServletFileUpload.isMultipartContent(request);
        if (!isMultipart) {
            LOG.WARN(this, "Must upload with a multipart form.");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        //  Create a factory for disk-based file items
        FileItemFactory factory = new DiskFileItemFactory(10000,
            new File(System.getProperty("catalina.base"), "temp"));

        //  Create a new file upload handler
        ServletFileUpload servletFileUpload = new ServletFileUpload(factory);
        servletFileUpload.setSizeMax(100000000);
        try {
        	LOG.INFO(this, "Upload of index " + request.getParameter("index") + " start.");
        	
            PrintWriter out = response.getWriter();

            // Parse the request
            List items = servletFileUpload.parseRequest(request);
            String index = request.getParameter("index");
            String source = request.getParameter("source");
            String deploy = request.getParameter("deploy");
            if (index == null || source == null) {
                LOG.WARN(this, "Attempted to upload without a source or index name.");
                out.println("Attempted to upload without a source or index name.");
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }

            File file = s_indexManager.getPath(source, index, true, false);
            if (file == null) {
                LOG.WARN(this, "Failure uploading index, can't build path.");
                out.println("Failure uploading index, can't build path.");
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }

            // Now retrieve and save the files
            Iterator iter = items.iterator();
            while (iter.hasNext()) {
                FileItem item = (FileItem) iter.next();
                if (!item.isFormField()) {
                    LOG.DEBUG(this, "Uploading index file [" + item.getSize() + 
                        " bytes]: " + file.getAbsolutePath());

                    // Writes the file to the filesystem...
                    item.write(file);
                }
            }

            LOG.INFO(this, "Upload of index " + index + " complete.");
            out.println("OK");
            boolean reloaded = s_indexManager.reloadIndex(source, index);
            LOG.INFO(this, "Reload of index " + index + " after upload: " + (reloaded ? "success" : "failed"));
            if (reloaded && "true".equalsIgnoreCase(deploy)) {
                s_indexManager.deployIndex(source, index, null);
            }
            response.setStatus(HttpServletResponse.SC_OK);
        } catch (Exception e) {
            LOG.WARN(this, e, "Failed to upload index.");
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    private boolean isAuthorized(HttpServletRequest request) {
        String isSu = (String) request.getAttribute(LoginUtil.AUTH_ISSU);
        return "true".equalsIgnoreCase(isSu) || "1".equals(isSu)
                || StringUtils.isNotBlank(request.getHeader("X-EBAY-TF-AUTHORIZATION"));
    }
}
