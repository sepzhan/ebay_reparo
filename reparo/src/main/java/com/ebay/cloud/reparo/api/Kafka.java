package com.ebay.cloud.reparo.api;

import java.util.ArrayList;
import java.util.List;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.I0Itec.zkclient.ZkClient;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.messaging.kafka.KafkaConsumerInitializer;
import com.ebay.cloud.reparo.messaging.kafka.KafkaConsumerManager;
import com.ebay.cloud.reparo.messaging.kafka.KafkaRheosConsumerManager;
import com.ebay.cloud.reparo.messaging.kafka.kafkaAdminUtils;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

@Path("/kafka")
public class Kafka {

	/**
	 * Get kafka topic partition
	 *
	 * @param topic Optional query parameter: topic
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("topic/partition")
	@Produces("application/json")
	public Response kafkaTopicPartitions(@QueryParam("topic") String topic, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("kafka", "Kafka", uriInfo, headers, request);
		String opage = "../console/kafka.jsp";

		ZkClient zkClient = null;
		String zookeeper = PaasContext.getProperty("kafka.zookeeper.vip",
				"10.64.200.174:2181,10.64.200.172:2181,10.64.200.175:2181");
		try {
			List<Entity> elist = new ArrayList<Entity>();
			if (!StringUtils.isBlank(topic)) {
				Entity e = new Entity("kafka_topic_partitions", "partition", topic);
				e.set("topic", topic);
				String count  = null;
				boolean exception = false;
				Exception error = null;
				try {
					zkClient = kafkaAdminUtils.getZkClient(zookeeper);
					count = kafkaAdminUtils.retrieveTopicPartitionCount(zkClient, topic).toString();
				} catch (Exception e2) {
					exception = true;
					error = e2;
				}
				if(StringUtils.isBlank(count)){
					try {
						count = kafkaAdminUtils.retrieveTopicPartitionCount(topic).toString();
					} catch (Exception e2) {
						error = e2;
						exception = true;
					}
				}
				
				if(StringUtils.isBlank(count) && exception){
					throw error;
				}
				e.set("topicPartitionCount", count);
				elist.add(e);
			} else {
				KafkaConsumerInitializer kafkaConsumerInitializer = KafkaConsumerInitializer.getInstance();
				KafkaRheosConsumerManager kafkaRheosConsumerManager = kafkaConsumerInitializer.getKafkaRheosManager();
				KafkaConsumerManager kafkaConsumerManager = kafkaConsumerInitializer.getKafkaConsumerManager();
				JSONObject kafkaConsumerProfiles = kafkaConsumerInitializer.getKafkaConsumerProfiles();
				if (kafkaConsumerProfiles.containsKey("results")) {
					JSONArray jsonArray = kafkaConsumerProfiles.getJSONArray("results");
					for (Object object : jsonArray) {
						JSONObject profile = (JSONObject) object;
						topic = profile.getString("topic");
						LOG.INFO(this, "load topic "+topic);
						String count  = null;
						if(null != kafkaRheosConsumerManager && kafkaRheosConsumerManager.getProfiles().containsKey(topic)){
							count = kafkaAdminUtils.retrieveTopicPartitionCount(topic).toString();
						}else if(null != kafkaConsumerManager && kafkaConsumerManager.getProfiles().containsKey(topic)){
							count = kafkaAdminUtils.retrieveTopicPartitionCount(zookeeper,topic).toString();
						}
						Entity e = new Entity("kafka_topic_partitions", "partition", topic);
						e.set("topic", topic);
						e.set("topicPartitionCount", count);
						elist.add(e);
					}
				}
			}

			EntityResult er = new EntityResult();
			er.setResult(elist);
			r.setResult(er);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		} finally {
			if (zkClient != null) {
				zkClient.close();
			}
		}

		return r.finish(output, callback, opage);
	}

	/**
	 * Update kafka partition topic
	 *
	 * @param topic Path parameter: topic
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("topic/partition/{topic}")
	@Produces("application/json")
	public Response topics(@PathParam("topic") final String topic,

			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("kafka", "Kafka", uriInfo, headers, request);
		String opage = "../console/kafka.jsp";

		try {
			String zookeeper = PaasContext.getProperty("kafka.zookeeper.vip",
					"10.64.200.174:2181,10.64.200.172:2181,10.64.200.175:2181");

			Boolean found = false;
			JSONObject kafkaConsumerProfiles = KafkaConsumerInitializer.getInstance().getKafkaConsumerProfiles();
			if (kafkaConsumerProfiles.containsKey("results")) {
				JSONArray jsonArray = kafkaConsumerProfiles.getJSONArray("results");
				for (Object object : jsonArray) {
					JSONObject profile = (JSONObject) object;
					if (StringUtils.endsWithIgnoreCase(topic, profile.getString("topic"))) {
						found = true;
						break;
					}
				}
			}

			if (!found) {
				LOG.ERROR(this, "Operation not allowed for the topic: " + topic);
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
			} else {
				kafkaAdminUtils.setTopicPartitionCount(zookeeper, topic,
						kafkaAdminUtils.retrieveTopicPartitionCount(zookeeper, topic) + 1);

				r.getStatus().setStatusCode(PaasStatus.OK);
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Operation failure: " + uriInfo.getPath());
			return r.redirect(opage, false);
		}

		return r.redirect(opage, false);
	}
}

