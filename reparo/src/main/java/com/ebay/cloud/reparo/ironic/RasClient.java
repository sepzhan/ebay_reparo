package com.ebay.cloud.reparo.ironic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import javax.ws.rs.core.MediaType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;

import org.apache.commons.lang.StringUtils;
import org.codehaus.jackson.annotate.JsonIgnoreProperties;
import org.codehaus.jackson.jaxrs.JacksonJaxbJsonProvider;

import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.util.LOG;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.UniformInterfaceException;
import com.sun.jersey.api.client.WebResource;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.api.client.filter.LoggingFilter;

public class RasClient {

	private WebResource rasResource;
	private String endpoint;
	private String user;
	private String password;
	private String token;

	public static RasClient newInstance(String rasEndpoint, String user, String password) {
		return new RasClient(rasEndpoint, user, password);
	}

	private RasClient(String rasEndpoint, String user, String password) {
		this.endpoint = rasEndpoint;
		this.user = user;
		this.password = password;
	}

	/**
	 * 
	 * @return
	 */
	public WebResource getRasResource() {
		if(rasResource != null) {
			return rasResource;
		}
		ClientConfig config = new DefaultClientConfig();
		config.getClasses().add(JacksonJaxbJsonProvider.class);
		Client client = Client.create(config);
		client.addFilter(new LoggingFilter());
		rasResource = client.resource(endpoint).path("services");
		return rasResource;
	}

	@SuppressWarnings("rawtypes")
	public String getToken() {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		if(token != null) {
			return token;
		}
		token = Authenticate.authenticateByKeystone(null, user, password, true, true);
		return token;
	}

	/**
	 * reserve a block of IPs
	 * @param subnet
	 * @param ipBlockSize
	 * @param dryRun
	 * @return
	 */
	public IpBlock reserveIpBlocks(String subnet, int ipBlockSize, boolean... dryRun) {
		IpReservationRequest req = IpReservationRequest.newRequest(subnet, ipBlockSize, ipBlockSize, dryRun);
		try {
			IpReservationResponse resp = getRasResource().path("reservations").path("reservecommit")
					.header("X-AUTH-TOKEN", getToken())
					.type(MediaType.APPLICATION_JSON_TYPE)
					.post(IpReservationResponse.class, req);
			List<String> block = new ArrayList<String>();
			for(ReservationRecord rec : resp.getReservationResults()) {
				block.add(rec.getAddress());
			}
			Collections.sort(block, new IPComparator());
			IpBlock ipBlock = new IpBlock(subnet, block.get(0), block.get(block.size() - 1), resp.getReservationId());
			ipBlock.setIps(block);
			return ipBlock;
		} catch (UniformInterfaceException x) {
			LOG.ERROR(this, x, "Failed reserving ip blocks in " + subnet+",error "+x.getMessage());
			return null;
		}
	}

	public static class IPComparator implements Comparator<String> {

		@Override
		public int compare(String ip1, String ip2) {
			return atol(ip1).compareTo(atol(ip2));
		}

		private Long atol(String ip) {
			String[] bytes = StringUtils.split(ip, '.');
			long ret = 0;
			for(int i = 0; i < bytes.length; i++) {
				long t = Integer.parseInt(bytes[i]) & 0xFF;
				ret += t << (3-i) * 8;
			}
			return ret;
		}
		
	}
	public static class IpBlock {
		private String cidr;
		private String start;
		private String end;
		private String reservationId;
		private List<String> ips;
		public String getCidr() {
			return cidr;
		}
		public void setCidr(String cidr) {
			this.cidr = cidr;
		}
		public String getStart() {
			return start;
		}
		public void setStart(String start) {
			this.start = start;
		}
		public String getEnd() {
			return end;
		}
		public void setEnd(String end) {
			this.end = end;
		}
		public String getReservationId() {
			return reservationId;
		}
		public void setReservationId(String reservationId) {
			this.reservationId = reservationId;
		}
		public List<String> getIps() {
			return ips;
		}
		public void setIps(List<String> ips) {
			this.ips = ips;
		}
		public IpBlock(String cidr, String start, String end, String reservationId) {
			this.cidr = cidr;
			this.start = start;
			this.end = end;
			this.reservationId = reservationId;
		}
	}

	@XmlRootElement
	@SuppressWarnings("unused")
	private static class IpReservationRequest {
		private String useCaseId = "find_contiguous_ip";
		//FIXME: if owner is "DL-eBay-C3-Dev", reparo unable to roll back reservation
		private String resourceOwner = "_REPARO_ADMIN";
		private boolean debugMode = false;
		private String runMode = "Normal";
		private IpReservationParams parameters;
		public String getUseCaseId() {
			return useCaseId;
		}
		public void setUseCaseId(String useCaseId) {
			this.useCaseId = useCaseId;
		}
		public String getResourceOwner() {
			return resourceOwner;
		}
		public void setResourceOwner(String resourceOwner) {
			this.resourceOwner = resourceOwner;
		}
		public boolean isDebugMode() {
			return debugMode;
		}
		public void setDebugMode(boolean debugMode) {
			this.debugMode = debugMode;
		}
		public String getRunMode() {
			return runMode;
		}
		public void setRunMode(String runMode) {
			this.runMode = runMode;
		}
		public IpReservationParams getParameters() {
			return parameters;
		}
		public void setParameters(IpReservationParams parameters) {
			this.parameters = parameters;
		}

		public static IpReservationRequest newRequest(String subnet, int minIps, int maxIps, boolean... dryRun) {
			IpReservationRequest req = new IpReservationRequest();
			if(dryRun != null && dryRun.length > 0) {
				if(dryRun[0]) {
					req.setRunMode("DryRun");
				}
			}
			IpReservationParams params = new IpReservationParams();
			params.setSubnet(subnet);
			params.setMaxIps(maxIps);
			params.setMinIps(minIps);
			req.setParameters(params);
			return req;
		}
	}

	@XmlRootElement
	@SuppressWarnings("unused")
	private static class IpReservationParams {
		private String subnet;
		@XmlElement(name="min_ips")
		private int minIps;
		@XmlElement(name="max_ips")
		private int maxIps;
		public String getSubnet() {
			return subnet;
		}
		public void setSubnet(String subnet) {
			this.subnet = subnet;
		}
		public int getMinIps() {
			return minIps;
		}
		public void setMinIps(int minIps) {
			this.minIps = minIps;
		}
		public int getMaxIps() {
			return maxIps;
		}
		public void setMaxIps(int maxIps) {
			this.maxIps = maxIps;
		}
	}

	@XmlRootElement
	@JsonIgnoreProperties(ignoreUnknown=true)
	@SuppressWarnings("unused")
	private static class IpReservationResponse {
		private String reservationId;
		private List<ReservationRecord> reservationResults;
		private int resourceCount;
		public String getReservationId() {
			return reservationId;
		}
		public void setReservationId(String reservationId) {
			this.reservationId = reservationId;
		}
		public List<ReservationRecord> getReservationResults() {
			return reservationResults;
		}
		public void setReservationResults(List<ReservationRecord> reservationResults) {
			this.reservationResults = reservationResults;
		}
		public int getResourceCount() {
			return resourceCount;
		}
		public void setResourceCount(int resourceCount) {
			this.resourceCount = resourceCount;
		}
	}

	@XmlRootElement
	@SuppressWarnings("unused")
	private static class ReservationRecord {
		private String address;
		private String resourceId;
		@XmlElement(name="_type")
		private String type;
		public String getAddress() {
			return address;
		}
		public void setAddress(String address) {
			this.address = address;
		}
		public String getResourceId() {
			return resourceId;
		}
		public void setResourceId(String resourceId) {
			this.resourceId = resourceId;
		}
		public String getType() {
			return type;
		}
		public void setType(String type) {
			this.type = type;
		}
	}
}
