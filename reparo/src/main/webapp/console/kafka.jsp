<%@page import="java.net.URLEncoder"%>
<%@page import="java.util.ArrayList"%>
<%@page import="java.util.List"%>
<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="org.apache.http.NameValuePair"%>
<%@page import="org.apache.http.client.entity.UrlEncodedFormEntity"%>
<%@page import="org.apache.http.message.BasicNameValuePair"%>
<%@page import="com.ebay.cloud.reparo.peers.PeersManager"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil"%>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil.OpType"%>
<%@page import="net.sf.json.JSONObject"%>
<%@page import="net.sf.json.JSONSerializer"%>
<%@page
	import="com.ebay.cloud.reparo.messaging.kafka.KafkaConsumerInitializer"%>
<%@page import="net.sf.json.JSONArray"%>
<%@page import="net.sf.json.JSONObject"%>

<%@include file="nav.jsp"%>

<div id="page">

	<h2>kafka</h2>

	<div class="resultdata">
		<%
			EntityResponse it = (EntityResponse) pageContext.findAttribute("it");
			EntityResult result = (it == null
					? null
					: (it.getResult() == null || it.getResult().getResult() == null
							|| it.getResult().getTotalNum() == 0) ? null : it.getResult());
			if (result == null) {
				try {
					List<Entity> elist = new ArrayList<Entity>();

					JSONObject kafkaConsumerProfiles = KafkaConsumerInitializer.getInstance()
							.getKafkaConsumerProfiles();
					if (kafkaConsumerProfiles.containsKey("results")) {
						JSONArray jsonArray = kafkaConsumerProfiles.getJSONArray("results");
						for (Object object : jsonArray) {
							JSONObject profile = (JSONObject) object;
							String topic = profile.getString("topic");
							String consumerThreadsCount = profile.getString("consumerThreadsCount");
							String enabled = profile.getString("enabled");

							Entity e = new Entity("kafka_topics_information", "topic", topic);

							e.set("topic", topic);
							e.set("consumerThreadsCount", consumerThreadsCount);

							e.set("enabled", enabled);
							elist.add(e);
						}
					}

					result = new EntityResult();
					result.setResult(elist);

				} catch (Exception e) {
					out.write("<td colspan=2>Failure retrieving kafka informations: " + e.getMessage() + "</td>");
				}
			}

			if (result == null || result.getTotalNum() == 0) {
		%>
		No kafka topics found.
		<%
			} else {
		%>
		<table class="table table-condensed table-nonfluid">
			<tbody>
				<tr>
					<td style="text-align: center"><b>Topic Counts</b><br />
						<div class="btn btn-small"
							onclick="$.uiTableFilter($('#dTable'), '');">
							<h4><%=result.getTotalNum()%></h4>
						</div></td>

					<td style="text-align: center"><b>Enabled</b><br />
						<div class="btn btn-success btn-small"
							onclick="$.uiTableFilter($('#dTable'), '');">
							<h4><%=result.countEntities("enabled", "true")%></h4>
						</div></td>

					<td style="text-align: center"><b>Disabled</b><br />
						<div class="btn btn-warning btn-small"
							onclick="$.uiTableFilter($('#dTable'), '');">
							<h4><%=result.countEntities("enabled", "false")%></h4>
						</div></td>
				</tr>
			</tbody>
		</table>

		<table id="dTable"
			class="tablesorter table table-bordered table-striped table-condensed">
			<thead>
				<tr>
					<th nowrap>Topic</th>
					<th nowrap>Consumer Threads Count</th>
					<th nowrap>Topic Partitions Count</th>
					<th nowrap>Status</th>
					<th nowrap></th>
				</tr>
			</thead>
			<tbody>
				<%
					for (Entity entity : result.getResult()) {
						String id = entity.get("topic");
						String[] ids = id.split("\\.");
						if(ids.length > 1){
							id = StringUtils.join(ids, "");
						}
						
				%>
				<tr valign=top>
					<td nowrap><%=entity.get("topic")%></td>
					<td nowrap><%=entity.get("consumerThreadsCount")%></td>
					<td nowrap><div
							id="div_<%=id%>_partition_count">
							<img src="/img/load.gif"
								id="<%=id%>_partition_loading_indicator"
								style="display: block; position: relative; width: 20px" />
						</div></td>
					<td>
						<%
							if (Boolean.valueOf(entity.get("enabled"))) {
						%> <span class="label label-success">Enabled</span> <%
 	} else {
 %> <span class="label label-warning">Disabled</span> <%
 	}
 %>
					</td>
					<td nowrap>
						<div class="navcog">
							<ul class="nav nav-list">
								<li class="dropdown" id="i<%=entity.get("topic")%>"><a
									class="btn dropdown-toggle" data-toggle="dropdown"
									href="#i-<%=entity.get("topic")%>"> <i class="icon-cog"></i>
										<b class="caret"></b></a>
									<ul class="dropdown-menu pull-right">
										<li class="line-height: 20px;white-space: nowrap;">
											<form method="POST" id="form1<%=entity.get("topic")%>"
												action="/reparo/kafka/topic/partition/<%=entity.get("topic")%>"
												style="padding: 0px; margin: 0px;"></form> <a
											href="javascript:{}"
											onclick="if(confirm('Are you sure to add one partirion for the topic: <%=entity.get("topic")%>?')) {$('#form1<%=entity.get("topic")%>').submit(); }return false;">Add
												Topic Partition</a>
										</li>
									</ul></li>
							</ul>
						</div>
					</td>
				</tr>
				<%
					}
				%>
			</tbody>
		</table>

		<div id="div_partition-loading-indicator"></div>
		<div id="div_page-loading-indicator">
			<img src="/img/load.gif"
				style="display: none; position: relative; width: 20px" />
		</div>

		<script type="text/javascript">
			function onLoadTopicPartitionSchedule() {
				try {
					$
							.ajax({
								url : '/reparo/kafka/topic/partition?output=json',
								processData : false,
								contentType : false,
								type : 'GET',
								dataType : 'JSON',
								cache : false,
								beforeSend : function() {
									// $('#div_partition-loading-indicator').show();
								},
								complete : function() {
									// $('#div_partition-loading-indicator').hide();
								},
								success : function(data) {
									var status = data.status;
									if ("OK" == status.status) {
										if (data.result.totalNum > 0) {
											$(data.result.result)
													.each(
															function() {
																var id = this.topic;
																id = id.split('.').join('');
																
																div_id = "div_"
																		+ id
																		+ "_partition_count";

																loading_indicator = this.topic_partition_loading_indicator;

																$(
																		"#"
																				+ loading_indicator)
																		.hide();

																$("#" + div_id)
																		.html(
																				this.topicPartitionCount);
															});
										} else {
											$(
													"#div_partition-loading-indicator")
													.html(
															"No topic partition information found.");
										}
									} else {
										var message = status.message;
										$("#div_partition-loading-indicator")
												.html(message);
									}
								},
								error : function(err) {
									$("#div_partition-loading-indicator").html(
											err);
								}
							});
				} catch (err) {
					$("#div_partition-loading-indicator").html(err.description);
				}
			}

			$(document).ready(function(event) {
				$('#div_page-loading-indicator').hide();

				$(document).ajaxSend(function(event, request, settings) {
				});

				$(document).ajaxComplete(function(event, request, settings) {
				});

				onLoadTopicPartitionSchedule();
			});
		</script>
		<%
			}
		%>
	</div>

</div>
<%@include file="footer.jsp"%>
