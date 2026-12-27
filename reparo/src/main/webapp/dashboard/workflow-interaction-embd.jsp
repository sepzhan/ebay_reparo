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



<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
<html>
<head>
<title>Reparo Dashboard</title>
    <meta name="author" content="Tod Sambar" />
    <meta http-equiv="content-type" content="text/html; charset=UTF-8">
    <link rel="shortcut icon" href="/img/<%=PaasContext.getBuildId()%>/favicon.ico" type="image/vnd.microsoft.icon" />
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap-responsive.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/reparo.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquerysteps.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/font-awesome-4.5.0/css/font-awesome.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/tooltipster.css" />
    <link rel="alternative" type="application/rss+xml" href="/reparo/rss/*" title="Reparo Activity Feed" />
    <script src="/js/<%=PaasContext.getBuildId()%>/jquery-3.6.0.min.js"></script>
	<script src="/js/<%=PaasContext.getBuildId()%>/jquery-migrate-3.3.2.min.js"></script>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquery-ui.css"/>
    <script src="/js/<%=PaasContext.getBuildId()%>/bootstrap.min.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/highcharts-6.0.7.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/knob.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/nav.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/position.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/jquery.tooltipster.min.js"></script>
	
	<style>

/* examples
-------------------------------------------------- */

/* Base class */
.bs-docs-example {
	position: relative;
	margin: 0 0 0 0px;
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

.bs-docs-example.workflow-not-filled:after {
	content: "Please complete the following form";
}

.bs-docs-example.workflow-filled:after {
	content: "The result has been submitted, no further action required";
}

</style>
</header>
<body style="margin:0 0 0 0;padding:0 0 0 0;" onload='loadComplete()'>
<!-- 		<div class="interaction-box" style="margin: 0px">
 			<div class="box-header" style="background: #EFEFEF">
				<i class="icon-tasks"></i> Workflow Interaction Form
			</div> 
			<div class="box-table">
				<div class="content-inner">-->
					<%
						EntityResponse it = null;
						try {
							it = (EntityResponse) pageContext.findAttribute("it");
						} catch (Exception e) {
					%>
					<%=(e.getMessage())%>
					<%
						}
						EntityResult result = null;
						if (it != null) {
							String successMsg = it.getStatus().getMessage();
							result = (it == null
									? null
									: (it.getResult() == null || it.getResult().getResult() == null
											|| it.getResult().getTotalNum() == 0) ? null : it.getResult());
						}
						int size = 0;
						if (result == null || result.getTotalNum() == 0) {
					%>
					<span class="label error-occur-label" style="margin-left: -5px; margin-right: 5px; display: true"><%=((result == null || result.getTotalNum() == 0))%></span>
					<%
						} else {
					%>

					<div class="bs-docs-example workflow-not-filled"
						style="padding: 40px 0 0 4px;" id="workflow-data-container">
						<div style="margin: 0px 0px 0px 5px; min-height: 120px">
							<%
								for (Entity entity : result.getResult()) {
										if (StringUtils.equalsIgnoreCase(entity.getType(), "WorkflowInteractionSchema")) {
											String projectId = entity.get("projectId");
											String jobId = entity.get("jobId");
											String taskDefKey = entity.get("taskDefKey");
											String taskId = entity.get("taskId");
											String schema = entity.get("questionnaire");
											String introInfo = entity.get("introInfo");
											String lastUpdateAssignee = entity.get("lastUpdateAssignee");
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
								
							<span class="label workflow-task-last-update-assignee-label"
								style="margin-left: -5px; margin-right: 5px; display: none"><%=StringUtils.defaultString(lastUpdateAssignee)%></span>
							<div>
								<div>
									<span><%=StringUtils.defaultString(introInfo) %></span>
								</div>
								<hr/>
								<form id="interaction-form" name="interaction-form"
									class="interaction-form" method=post></form>
								<div><span id="res" class="format"></span></div>
								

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
				<!--</div>
			 </div>
		</div> -->





	<!-- footer start -->

	<%@page import="com.ebay.cloud.reparo.api.data.PaasResponse"%>
	<%@page import="com.ebay.cloud.reparo.api.data.PaasStatus"%>
	<%@page import="org.apache.commons.lang.StringUtils"%>

	<!-- </div></div> -->

	<%@page import="com.ebay.cloud.reparo.config.PaasContext"%>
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
	$(document)
			.ready(
					function() {
						try {
							var message = getQueryString("message");
							if (message != null && message.length > 0) {
								console.log("message " + message);
								console.log(message.replace(/\+/g, " "));
							}
						} catch (e) {
							console.log(e)
						}
						try {
							var errorMessage = getQueryString("errorMessage");
							if (errorMessage != null && errorMessage.length > 0) {
								console.log("errorMessage " + errorMessage);
								console.log(errorMessage.replace(/\+/g, " "));
							}
						} catch (e) {
							console.log(e)
						}

						try {
							var errorOccur = $(".error-occur-label").text();
							if (errorOccur == "true") {
								$(".interaction-box").each(function() {
									$(this).hide();
								});
								return;
							}
						} catch (e) {
							console.log(e)
						}

						try {
							if(window.parent.hideLoadingDiv) {
								window.parent.hideLoadingDiv();
							}
							
							var projectId = $(".workflow-project-id-label")
									.text();
							var jobId = $(".workflow-job-id-label").text();
							var taskDefKey = $(".workflow-task-def-key-label")
									.text();
							var taskId = $(".workflow-task-id-label")
							.text();
							
							var lastUpdateAssignee = $(".workflow-task-last-update-assignee-label").text();
							var questionnaireJson = JSON.parse($(
									".workflow-task-interaction-label").text());
							var schemaJson = questionnaireJson.schema;
							var valueJson = questionnaireJson.value;
							var formJson = questionnaireJson.form;
							
							// console.log(formJson);
							$('.interaction-form')
									.jsonForm(
											{
												schema : schemaJson,
												// form: formJson,
												value : valueJson,
												onSubmit : function(errors,
														values) {
													if (errors) {
														if(window.parent.handlerMessage) {
											    			window.parent.handlerMessage('<p>Errors found: </p>'+ errors);
											    		}
														console.log('<p>Errors found: </p>'+ errors);
													} else {
														var result = confirm("Do you want to submit this form?");
														if (result != true) {
															return false;
														}
														submitValues(
																projectId,
																jobId,
																taskDefKey,
																taskId,
																JSON.stringify(values));
													}
													return false;
												}
											});
							// console.log($(".workflow-task-interaction-label").text());
							if (valueJson != null) {
								$("#interaction-form").each(function() {
									$(this).find(":input").each(function() {
										$(this).attr('disabled', true);
									});
								});
								console.log("The interaction result has been submitted, no further action required.");
								$('#workflow-data-container').removeClass('workflow-not-filled');
								$('#workflow-data-container').addClass('workflow-filled');
							}
						} catch (e) {
							console.log(e)
						}

						
					});
	
	function loadComplete() {
		try {
			$(".search-header").hide();
			var taskId = $(".workflow-task-id-label").text();
			var bodyHeight = $('body').height();
			// console.log(bodyHeight);
		} catch (e) {
			console.log(e)
		}
	}


	function submitValues(projectId, jobId, taskDefKey, taskId, values) {
		// $('#res').html(JSON.stringify(values, null, 2));

		$.ajax({
		    type:"POST",
		    url:"/reparo/workflow/project/" + projectId + "/job/" + jobId
			+ "/interaction/" + taskDefKey + "/"+taskId+"?output=json",
		    data: values,
		    contentType: "application/json",
		    beforeSend:function(){
		    	$("#interaction-form").each(function() {
					$(this).find(":input").each(function() {
						$(this).attr('disabled', true);
					});
				});
		    	if(window.parent.updateInteractionFromVal) {
					window.parent.updateInteractionFromVal(taskDefKey, values);
				}
		    },
		    success:function(data){
		    	if(data.status.statusCode == 500) {
		    		var errMsg = data.status.message;
		    		if(window.parent.handlerMessage) {
		    			window.parent.handlerMessage(errMsg);
		    		}
		    	} else {
		    		if(window.parent.refreshJobDetailPage) {
						window.parent.refreshJobDetailPage();
					}
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){

		    },
		    error: function(){
		    }
		 });
		//window.parent.window.location.reload();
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
