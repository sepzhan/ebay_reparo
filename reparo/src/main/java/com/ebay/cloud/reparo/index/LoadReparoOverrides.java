package com.ebay.cloud.reparo.index;

import java.io.File;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import org.apache.commons.fileupload.FileItem;
import org.apache.commons.fileupload.disk.DiskFileItemFactory;
import org.apache.commons.fileupload.servlet.ServletFileUpload;
import org.apache.http.entity.mime.MultipartEntity;
import org.apache.http.entity.mime.content.FileBody;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.util.ServletUtils;


public class LoadReparoOverrides {
	public boolean  deployOverrides(HttpServletRequest request) {
		LOG.INFO(this, "reached deploy overrides method");
		PeersManager peersManager = PeersManager.getInstance();
		boolean result=true;
		for (String peer: peersManager.getActivePeers()) {
			if (! deployReparoOverrides(peer, request)){
				result=false;
			}
		}
		return result;
	}

	private boolean deployReparoOverrides(String peer, HttpServletRequest request) {
		// Don't distribute to yourself
	    if (PeersManager.getInstance().isLocalhost(peer)) {
			return true;
		}
		LOG.INFO(this, "reached deploy override for peer - " + peer);
		String filelocation = PaasContext.getProperty("ctx.overrides.dir") + "/" + 
				PaasContext.getProperty("ctx.overrides.file");
	    File f = new File(filelocation);
		if (f == null || !f.exists()) {
			LOG.DEBUG(this, "Failure deploy reparo.overrides to " + peer +
				", file not found");
			return false;
		}

		try {
			String urlstr = "http://" + peer + ":8080/reparo/utilities/uploadreparooverrides";
			MultipartEntity entity = new MultipartEntity();
			entity.addPart("indexFile", new FileBody(f, "application/zip"));
			LOG.INFO(this, (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME));
			String resp = NetworkUtil.perform(urlstr, entity, OpType.POST, null,
					(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME), null, 
					null, 
					ServletUtils.getCookie(request, LoginUtil.AUTH_COOKIE_NAME), NetworkUtil.POST_TIMEOUT, true);
			if (resp == null || !resp.contains("OK")) {
				LOG.ERROR(this, "Failed uploading reparo.overrides to " + peer + " : " + resp);
				return false;
			}
			return true;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed distributing reparo.overrides  to " + peer);
		}

		return false;
	}
	
	public boolean fileupload(HttpServletRequest request) {
		String UPLOAD_DIRECTORY = PaasContext.getProperty("ctx.overrides.dir") + "/" +
			PaasContext.getProperty("ctx.overrides.file");
		// process only if its multipart content
		if (ServletFileUpload.isMultipartContent(request)) {
			try {
				List < FileItem > multiparts = new ServletFileUpload(
					new DiskFileItemFactory()).parseRequest(request);

				for (FileItem item: multiparts) {
					if (!item.isFormField()) {
						item.write(new File(UPLOAD_DIRECTORY));
					}
				}
				LOG.INFO(this, "reparo.overrides uploaded sucessfully");
				return true;
			} catch (Exception ex) {
				LOG.INFO(this, "reparo.overrides file upload failed due to - " + ex.getMessage());
			}

		} else {
			LOG.DEBUG(this, "This servlet only handles file upload request");
		}
		return false;
	}
}