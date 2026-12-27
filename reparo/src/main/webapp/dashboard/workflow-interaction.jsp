<%@page import="java.util.List"%>
<%@page import="java.util.Map"%>
<%@page import="java.util.TreeSet"%>
<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.jobs.JobsManager"%>
<%@page import="com.ebay.cloud.reparo.scheduler.DescribeUtils"%>
<%@page
	import="com.ebay.cloud.reparo.workflow.engine.WorkflowEngineClient"%>
<%@include file="../header.jsp"%>

<style>

/* examples
-------------------------------------------------- */

/* Base class */
.bs-docs-example {
	position: relative;
	margin: 0 0 20px 0;
	padding: 30px 0px 0px 10px;
	*padding-top: 19px;
	background-color: #fff;
	border: 1px solid #ddd;
	-webkit-border-radius: 4px;
	-moz-border-radius: 4px;
	border-radius: 4px;
}

/* Echo out a label for the example */
.bs-docs-example:after {
	position: absolute;
	top: -1px;
	left: -1px;
	padding: 3px 7px;
	font-size: 12px;
	font-weight: bold;
	background-color: #f5f5f5;
	border: 1px solid #ddd;
	color: #9da0a4;
	-webkit-border-radius: 4px 0 4px 0;
	-moz-border-radius: 4px 0 4px 0;
	border-radius: 4px 0 4px 0;
}

.bs-docs-example.workflow:after {
	content: "Please complete the following form: ";
}
</style>


<div class="resultdata">
	<div class="interaction-box" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-tasks"></i> Workflow Form
		</div>
		<div class="box-table">
			<div class="content-inner">
				<%
					EntityResponse it = null;
					try {
						it = (EntityResponse) pageContext.findAttribute("it");
					} catch(Exception e) {
						%>
							<%=(e.getMessage())%>
						<%
					}
					EntityResult result = null;
					if(it != null) {
						String successMsg = it.getStatus().getMessage();
						result = (it == null
								? null
								: (it.getResult() == null || it.getResult().getResult() == null
										|| it.getResult().getTotalNum() == 0) ? null : it.getResult());
					}
					int size = 0;
					if (result == null || result.getTotalNum() == 0) {
				%>
				<span class="label error-occur-label"
							style="margin-left: -5px; margin-right: 5px; display: true"><%=((result == null || result.getTotalNum() == 0))%></span>
				<%
					} else {
				%>

				<div class="bs-docs-example workflow"
					style="padding: 40px 0 0 10px;">
					<div class="project-roles-workflowdef"
						style="margin: 0px 0px 15px 5px; min-height: 200px">
						<%
							for (Entity entity : result.getResult()) {
									if (StringUtils.equalsIgnoreCase(entity.getType(), "WorkflowInteractionSchema")) {
										String projectId = entity.get("projectId");
										String jobId = entity.get("jobId");
										String taskDefKey = entity.get("taskDefKey");
										String taskId = entity.get("taskId");
										String schema = entity.get("questionnaire");
										String introInfo = entity.get("introInfo");
						%>
						<span class="label workflow-project-id-label"
							style="margin-left: -5px; margin-right: 5px; display: none"><%=StringUtils.defaultString(projectId)%></span>
						<span class="label workflow-job-id-label"
							style="margin-left: -5px; margin-right: 5px; display: none"><%=StringUtils.defaultString(jobId)%></span>
						<span class="label workflow-task-def-key-label"
							style="margin-left: -5px; margin-right: 5px; display: none"><%=StringUtils.defaultString(taskDefKey)%></span>
						<span class="label workflow-task-id-label"
								style="margin-left: -5px; margin-right: 5px; display: none"><%=StringUtils.defaultString(taskId)%></span>
							
						<span class="label workflow-task-interaction-label"
							style="margin-left: -5px; margin-right: 5px; display: none"><%=StringUtils.defaultString(schema)%></span>
						<div>
							<div>
								<span><%=StringUtils.defaultString(introInfo)%></span>
							</div>
							<hr/>
							<form id="interaction-form" name="interaction-form"
								class="interaction-form" method="POST"></form>
							<div id="res" class="alert;hide"></div>
							<form id="updateInteractionForm" name="updateInteractionForm">
								<textarea rows="6" class="span3 interaction-result"
									id="interactionResult" name="interactionResult"
									placeholder="Interaction Result in Json Format"
									style="display: none">{}</textarea>
							</form>
							<div>

								<span>Please check the following job for details:</span><br />
								<a class=""
									href="/reparo/jobs/details/<%=StringUtils.defaultString(jobId)%>"><%=StringUtils.defaultString(jobId)%></a>

							</div>
						</div>
						<%
							break;
									}
								}
						%>
					</div>
				</div>
				<%
					}
				%>
			</div>
		</div>
	</div>
</div>





<!-- footer start -->

<%@page import="com.ebay.cloud.reparo.api.data.PaasResponse"%>
<%@page import="com.ebay.cloud.reparo.api.data.PaasStatus"%>
<%@page import="org.apache.commons.lang.StringUtils"%>

<!-- </div></div> -->

<%@page import="com.ebay.cloud.reparo.config.PaasContext"%>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil"%>
<%
	String login = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
%>
<br style="clear: both" />
<hr class="clear" />

<footer>
	<span style="float: right; margin-right: 20px">&copy; 2017 eBay
		Inc. | <i><%=PaasContext.getEnvironment()%> | <%=PaasContext.getAppName()%>
			| Bd-<%=PaasContext.getBuildId()%></i> | <%=PaasContext.getHostname()%>
	</span>
</footer>
<br style="clear: both" />

<!-- </div> -->
<%
	PaasResponse fresponse = (PaasResponse) pageContext.findAttribute("it");
	if (fresponse != null) {
		PaasStatus fstatus = fresponse.getStatus();
		if (fstatus != null) {
			if (fstatus.getStatusCode() != PaasStatus.OK) {
%>
<script type="text/javascript">
            handleError("<%=fstatus.getMessage()%>");
            </script>
<%
	}
			if (fstatus.isSiteOutage()) {
%>
<script type="text/javascript">
            notifyOutage();
            </script>
<%
	}
			if (!fstatus.isHealthy() || !StringUtils.isBlank(fstatus.getOutageMessage())) {
%>
<script type="text/javascript">
            	handleAlert("<%=fstatus.getOutageMessage()%>");
</script>
<%
	}
		}
	}
%>
<script type="text/javascript">
	$(function() {
		$('window').on("unload", function() {
			$('body').removeClass('loading');
		});
	});
</script>
</body>
</html>
<!-- footer end -->


<script type="text/javascript"
	src="/js/<%=PaasContext.getBuildId()%>/jsonform/deps/jquery.min.js"></script>
<script type="text/javascript"
	src="/js/<%=PaasContext.getBuildId()%>/jsonform/deps/underscore.js"></script>
<script type="text/javascript"
	src="/js/<%=PaasContext.getBuildId()%>/jsonform/deps/opt/jsv.js"></script>
<script type="text/javascript"
	src="/js/<%=PaasContext.getBuildId()%>/jsonform/lib/jsonform.js"></script>

<script type="text/javascript">
	$(document).ready(
			function() {
				try {
					var message = getQueryString("message");
					if (message != null && message.length > 0) {
						console.log("message " + message);
						handleSuccess(message.replace(/\+/g, " "));
					}
				} catch (e) {
					console.log(e)
				}
				try {
					var errorMessage = getQueryString("errorMessage");
					if (errorMessage != null && errorMessage.length > 0) {
						console.log("errorMessage " + errorMessage);
						handleError(errorMessage.replace(/\+/g, " "));
					}
				} catch (e) {
					console.log(e)
				}

				try {
					var errorOccur = $(".error-occur-label").text();
					if(errorOccur == "true") {
						$(".interaction-box").each(function() {
							$(this).hide();
						});
						return;
					}
				} catch (e) {
					console.log(e)
				}

				try {
					var projectId = $(".workflow-project-id-label").text();
					var jobId = $(".workflow-job-id-label").text();
					var taskDefKey = $(".workflow-task-def-key-label").text();
					var taskId = $(".workflow-task-id-label").text();
					var questionnaireJson = JSON.parse($(".workflow-task-interaction-label").text());
					var schemaJson = questionnaireJson.schema;
					var valueJson = questionnaireJson.value;
					$('.interaction-form').jsonForm(
					{
						schema : schemaJson,
						value : valueJson,
						onSubmit : function(errors, values) {
							if (errors) {
								$('#res').html(
										'<p>Errors found: </p>'
												+ errors);
							} else {
								var result = confirm("Do you want to submit this form?");
								if (result != true) {
									return false;
								}
								submitValues(projectId, jobId,
										taskDefKey, taskId, JSON
												.stringify(values));
							}
							return false;
						}
					});
					// console.log($(".workflow-task-interaction-label").text());
					if(valueJson != null) {
						$("#interaction-form").each(function() {
							$(this).find(":input").each(function() {
								$(this).attr('disabled', true);
							});
						});
						handleError("The form result has been submitted, no further action required.");
					}
				} catch (e) {
					console.log(e)
				}

				try {
					$(".search-header").hide();
				} catch (e) {
					console.log(e)
				}
		});

	function submitValues(projectId, jobId, taskDefKey, taskId, values) {
		// $('#res').html(JSON.stringify(values, null, 2));
		$('#res').html(values);

		handleAlert("Processing workflow job with user inputs, please wait one moment...");
		// $('body').addClass('loading');

		$("#interactionResult").val(values);

		//var url = "/reparo/workflow/project/" + projectId + "/job/" + jobId
		//+ "/interaction/" + taskDefKey + "/"+taskId;

		// $("#updateInteractionForm").attr("action", url);
		// $("#updateInteractionForm").attr("method", "POST");
		// $("#updateInteractionForm").submit();

		$.ajax({
		    type:"POST",
		    url:"/reparo/workflow/job/"+jobId+"/manual?output=json",
		    data: values,
		    contentType: "application/json",
		    beforeSend:function(){
		    },
		    success:function(data){
		    	if(data.status.statusCode == 200) {
		    		$("#interaction-form").each(function() {
						$(this).find(":input").each(function() {
							$(this).attr('disabled', true);
						});
					});
		    		handleSuccess("The form has been submited successfully!");
		    	} else {
		    		var info = "<span>Error detected, please check the inputs and retry. Error message: </span><pre>" +  data.status.message + "</pre>";
		    		handleError(info);
		    	}
		    	hideContainer('AlertPanelDiv');
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    },
		    error: function(){
		    }
		 });
	}

	function getQueryString(name) {
		var reg = new RegExp("(^|&)" + name + "=([^&]*)(&|$)", "i");
		var r = window.location.search.substr(1).match(reg);
		if (r != null)
			return unescape(r[2]);
		return null;
	}

	function syntaxJson(data) {
		try {
			var json = data;
			if (typeof json != 'object') {
				json = JSON.parse(data);
			}
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return "<pre>" + json + "</pre>";
			}
		} catch (e) {
		}
		return "<pre>" + data + "</pre>";
	}

	function isJson(data) {
		try {
			json = JSON.parse(data);
			if (typeof json == 'object') {
				return true;
			}
		} catch (e) {
		}
		return false;
	}
</script>
