<%@page import="java.util.List"%>
<%@page import="java.util.Map"%>
<%@page import="java.util.TreeSet"%>
<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.jobs.JobsManager"%>
<%@page import="com.ebay.cloud.reparo.scheduler.DescribeUtils"%>
<%@page import="com.ebay.cloud.reparo.workflow.WorkflowConstants"%>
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
	content: "Choose a Worker Task: ";
}

.bs-docs-example.description:after {
	content: "Description ";
}

.bs-docs-example.mock:after {
	content: "Try it out ";
}

.bs-docs-example.inputs:after {
	content: "Inputs ";
}

.bs-docs-description {
	position: relative;
	margin: 0 0 20px 0;
	padding: 10px 10px 10px 10px;
	*padding-top: 19px;
	background-color: #fff;
	border: 1px solid #ddd;
	-webkit-border-radius: 4px;
	-moz-border-radius: 4px;
	border-radius: 4px;
}
</style>

<jsp:include page="navbar.jsp">
	<jsp:param name="header" value="workflow-tasks" />
</jsp:include>
<div class="resultdata">
	<div class="span11 box" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-tasks"></i> Worker Tasks
		</div>
		<div class="box-table">
			<div class="content-inner">
				<%
					EntityResponse it = (EntityResponse) pageContext.findAttribute("it");
					String successMsg = it.getStatus().getMessage();
					EntityResult result = (it == null
							? null
							: (it.getResult() == null || it.getResult().getResult() == null
									|| it.getResult().getTotalNum() == 0) ? null : it.getResult());
					int size = 0;
					if (result == null || result.getTotalNum() == 0) {
				%>
				No worker task information available
				<%
					} else {
				%>

				<div>
					<div class="bs-docs-example workflow"
						style="padding: 40px 0 0 20px;">
						<div style="float: right; padding-right: 10px;">
							<ul class="nav nav-pills" style="margin: 0 0 0 0">
								<li class="dropdown"><a class="btn dropdown-toggle"
									id="drop4" role="button" data-toggle="dropdown" href="#"><i
										class="icon-cog"></i> <b class="caret"></b> </a>
									<ul id="menu1" class="dropdown-menu pull-right" role="menu"
										aria-labelledby="drop4">
										<li role="presentation"><a href="#bs-docs-example-mock"
											role="menuitem" tabindex="-1" onclick="showMockSpace()">Try
												it out</a></li>
										<li role="presentation"><a class="encryt-text" role="menuitem"
											tabindex="-1" data-toggle="modal" href="#encryptTestModal">Encrypt
												Text</a></li>
										<li role="presentation" class="divider"></li>
										<li role="presentation"><a class="worker-task-update"
											role="menuitem" tabindex="-1" href="#">Sync To Engine</a></li>
										<li role="presentation"><a class="worker-task-update-all"
											role="menuitem" tabindex="-1" href="#">Sync All To Engine</a></li>

										<li role="presentation" class="divider"></li>
										<li role="presentation"><a class="worker-task-disable"
											role="menuitem" tabindex="-1" href="#">Disable</a></li>
									</ul></li>
							</ul>
							<form id="workerTaskForm" name="workerTaskForm"></form>
						</div>

						<ul class="nav nav-pills">
							<%
								for (Entity entity : result.getResult()) {
										if (StringUtils.equalsIgnoreCase(entity.getType(), "WorkerTask")) {
											String workerTaskName = entity.get("name");
											String workerTaskInputs = entity.get("taskInputs");
											String workerTaskDescription = entity.get("description");
											String workerTaskMockable = entity.get("mockable");
											String workerOutputTemplate = entity.get(WorkflowConstants.WORKFLOW_OUTPUT_EXAMPLE);
											if (StringUtils.isBlank(workerTaskDescription)) {
												workerTaskDescription = "No description found.";
											}
											if (StringUtils.isBlank(workerOutputTemplate)) {
												workerOutputTemplate = "";
											} else {
												workerOutputTemplate = workerOutputTemplate.replace("\"", "\\\"");
											}
							%>
							<li class="worker-task-name-li"
								title="<%=StringUtils.defaultString(workerTaskName)%>"
								onclick='selectWorkerTask(this, "<%=StringUtils.defaultString(workerTaskName)%>",<%=StringUtils.defaultString(workerTaskInputs)%>, "<%=StringUtils.defaultString(workerTaskDescription)%>", syntaxJson("<%=StringUtils.defaultString(workerOutputTemplate)%>"), <%=StringUtils.defaultString(workerTaskMockable)%>);'>
								<a href="javascript:{}"> <%=StringUtils.defaultString(workerTaskName)%></a>
							</li>
							<%
								}
									}
							%>

						</ul>
					</div>

					<div style="padding: 0px 0px 5px 0px;">
						<span class="label">Description</span>
					</div>

					<div class="bs-docs-description">
						<span class="worker-task-description">No description found</span>
					</div>

					<div style="padding: 0px 0px 5px 0px;">
						<span class="label">Inputs</span>
					</div>

					<div class="bs-docs-description">
						<table class="table table-condensed worker-task-inputs-table">
							<tbody>
								<tr>
									<td style="border: 0px;">No inputs found</td>
								<tr>
							</tbody>
						</table>
					</div>

					<div style="padding: 0px 0px 5px 0px;">
						<span class="label">Outputs</span>
					</div>

					<div class="bs-docs-description">
						<table class="table table-condensed worker-task-outputs-table">
							<tbody>
								<tr>
									<td style="border: 0px;">No outputs found</td>
								<tr>
							</tbody>
						</table>
					</div>

					<button class="btn showMockSpaceBtn" type="button"
						onclick="showMockSpace()"
						style="margin-bottom: 10px; padding-left: 15px; padding-right: 15px;">Try
						it out</button>

					<div class="bs-docs-example mock mock-space hidden"
						id="bs-docs-example-mock">
						<div class="worker-task-mock-inputs-div">
							<div style="margin: 0px 0 10px 0; padding: 0px 0px 5px 0px;">
								<span class="label">Enter the necessary inputs</span> <span
									class="label task-mock-name hidden">Enter the necessary
									inputs</span>
							</div>
							<table
								class="table table-condensed worker-task-mock-inputs-table">
								<tbody>
									<tr>
										<td style="border: 0px;">No inputs found</td>
									<tr>
								</tbody>
							</table>
							<button class="btn btn-primary" onclick="startMockTask()">Execute</button>
							<hr />
						</div>
						<div style="padding: 0px 0px 5px 0px;">
							<span class="label">Result</span>
						</div>
						<div class="task-mock-results"></div>
					</div>

				</div>


				<%
					}
				%>

			</div>
		</div>

	</div>
</div>

<!-- import model modal content -->
<div id="encryptTestModal" class="modal hide fade" tabindex="-1"
	role="dialog" aria-labelledby="myModalLabel" aria-hidden="true">
	<div class="modal-header">
		<button type="button" class="close" data-dismiss="modal"
			aria-hidden="true">&times;</button>
		<h3 id="encryptTestModalLabel">Encrypt Text</h3>
	</div>
	<div class="modal-body">
		<form id="encryptTextForm" name="encryptTextForm"
			class="form-horizontal" action="" method="post">
			<div class="control-group">
				<h4>Plain text to be encrypted</h4>
				<div>
					<!-- <input type="text" class="form-control plainTextToBeEncrypted"
						id="plainTextToBeEncrypted" name="plainTextToBeEncrypted"
						placeholder="Plain Text" autocomplete="off"> -->
						<textarea rows="10" style="width:97%" class="form-control plainTextToBeEncrypted"
						id="plainTextToBeEncrypted" name="plainTextToBeEncrypted" placeholder="Plain Text" autocomplete="off"></textarea>
					<hr />
					<div style="padding: 0px 0px 5px 0px;">
						<span class="label">Result</span>
					</div>
					<div class="plainTextToEncryptedDiv"></div>
				</div>
			</div>
		</form>
	</div>
	<div class="modal-footer">
		<button class="btn" data-dismiss="modal">Cancel</button>
		<button class="btn btn-primary" onclick="encrypt();">OK</button>
	</div>
</div>

<%@include file="../apifooter.jsp"%>

<script type="text/javascript">
	$(document).ready(function() {
		try {
			var message = getQueryString("message");
			if (message != null && message.length > 0) {
				handleSuccess(message.replace(/\+/g, " "));
			}
			var errorMessage = getQueryString("errorMessage");
			if (errorMessage != null && errorMessage.length > 0) {
				handleError(errorMessage.replace(/\+/g, " "));
			}
		} catch (e) {
		}

		var taskName = getQueryString("taskName");
		if (taskName != null && taskName.length > 0) {
			$(".worker-task-name-li").each(function() {
				if (this.title == taskName) {
					$(this).click();
				}
			});
		} else {
			$(".worker-task-name-li:first").click();
		}

		if (window.location.hash == "#encrypt") {
			$(".encryt-text").click();
		}
	});

	function selectWorkerTask(item, workerTaskName, workerTaskInputs, workerTaskDescription, workerOutputTemplate, workerTaskMockable) {
		// Setting
		$(".worker-task-name-inputs").text(workerTaskName + ' inputs ');
		$(".worker-task-description").text(workerTaskDescription);
		// Action
		$(".worker-task-update")
		.off()
		.click(
				function() {
					var result = confirm("Do you want to update this worker task ["
							+ workerTaskName + "] to workflow engine service?");
					if (result == true) {
						$("#workerTaskForm").attr(
								'action',
								"/reparo/workflow/tasks/"
										+ workerTaskName
										+ "/sync");
						$("#workerTaskForm").attr('method', "post");
						$("#workerTaskForm").submit();
					}
				});

		$(".worker-task-update-all")
		.off()
		.click(
				function() {
					var result = confirm("Do you want to update all worker tasks to workflow engine service?");
					if (result == true) {
						$("#workerTaskForm").attr(
								'action',
								"/reparo/workflow/tasks/sync");
						$("#workerTaskForm").attr('method', "post");
						$("#workerTaskForm").submit();
					}
				});

		// Mock Space
		if(workerTaskMockable == true) {
			$(".worker-task-mock-inputs-div").show();
			$(".task-mock-name").text(workerTaskName);
			$(".worker-task-mock-inputs-table").find("tbody").html("");
			$(".worker-task-mock-inputs-table").find("tbody").append("<tr><td style=\"border:0px;\"><span>Name</span></td><td style=\"border:0px;\"><span>Value</span></td></tr>");
			if (workerTaskInputs.length > 0) {
				$.each(workerTaskInputs, function(index, taskInputInfo) {
					var namePart = "<span class=\"morck-input-name\">"+taskInputInfo.name+"</span>";
					var inputPart = "<textarea rows=\"1\" class=\"span8 morck-input-value " + taskInputInfo.name+ "\" placeholder='"+$('<div/>').text(taskInputInfo.description).html()+"'></textarea>";

					if(taskInputInfo.required) {
						inputPart = "<div class=\"morck-input-value-div " + taskInputInfo.name+ "\"><textarea rows=\"1\" class=\"span8 morck-input-value " + taskInputInfo.name+ " required\" placeholder='"+$('<div/>').text(taskInputInfo.description).html()+"' required></textarea> &nbsp;<strong><span class=\"text-error\">*</span></strong></div>";
					}
					if((workerTaskName == "ShellTask" || workerTaskName == "KeystoneTokenTask") && (taskInputInfo.name == "password" || taskInputInfo.name == "privateKey" || taskInputInfo.name == "esamsNonKeyChannel")) {
						inputPart += "&nbsp;<a tabindex='-1' data-toggle='modal' href='#encryptTestModal'>Click Here to encrypt</a>&nbsp;";
					}
					var info = "<tr><td  width=\"15%\">" + namePart + "</td><td>"+inputPart+"</td></tr>";
					$(".worker-task-mock-inputs-table").find("tbody").append(info);
				});
			} else {
				$(".worker-task-mock-inputs-table")
				.find("tbody")
				.append(
						"<tr><td style=\"border:0px;\">No inputs required</td><tr>");
			}
			$(".task-mock-results").html(syntaxJson(""));
		} else {
			$(".worker-task-mock-inputs-table").find("tbody").html("");
			$(".task-mock-results").html(syntaxJson("This task does not support mock test."));
			$(".worker-task-mock-inputs-div").hide();
		}

		// Inputs
		$(".worker-task-inputs-table").find("tbody").html("");
		if (workerTaskInputs.length > 0) {
			$(".worker-task-inputs-table")
					.find("tbody")
					.append(
							"<tr><td style=\"border:0px;\" width=\"15%\">Name</td><td style=\"border:0px;\" width=\"8%\">Type</td><td style=\"border:0px;\" width=\"8%\">Required</td><td style=\"border:0px;\">Description</td></tr>");
			$.each(workerTaskInputs, function(index, taskInfo) {
				var desp = $('<div/>').text(taskInfo.description).html() ;
				if((workerTaskName == "ShellTask" || workerTaskName == "KeystoneTokenTask") && (taskInfo.name == "password" || taskInfo.name == "privateKey" || taskInfo.name == "esamsNonKeyChannel")) {
					desp += "&nbsp;<a tabindex='-1' data-toggle='modal' href='#encryptTestModal'>Click Here to encrypt</a>";
				}
				var info = "<tr><td>" + taskInfo.name + "</td><td>"
						+ taskInfo.type + "</td><td>" + taskInfo.required
						+ "</td><td>" + desp+ "</td></tr>";
				$(".worker-task-inputs-table").find("tbody").append(info);
			});
		} else {
			$(".worker-task-inputs-table")
					.find("tbody")
					.append(
							"<tr><td style=\"border:0px;\">No inputs found</td><tr>");
		}

		$(".worker-task-outputs-table").find("tbody").html("");
		$(".worker-task-outputs-table").find("tbody").append("<tr><td style=\"border:0px;\" width=\"15%\">Name</td><td style=\"border:0px;\" width=\"8%\">Type</td><td style=\"border:0px;\" width=\"8%\">Required</td><td style=\"border:0px;\">Description</td></tr>");
		$(".worker-task-outputs-table").find("tbody").append("<tr><td>"+workerTaskName+"_output</td><td>Json</td><td>false</td><td class=\"output_desp\">&lt;WorkerTaskName&gt;_output is used as the output name in default. One can override it by giving new one, such as \"result\".</td><tr>");

		if(workerOutputTemplate.length > 0) {
			$(".worker-task-outputs-table").find("tbody").find(".output_desp").append("<br/><span class=\"label\" style=\"margin: 10px 0px 5px 0px\">Output Example</span>");
			$(".worker-task-outputs-table").find("tbody").find(".output_desp").append(workerOutputTemplate);
		}

		// UI
		$(".worker-task-name-li").each(function() {
			$(this).removeClass("active");
		});
		$(item).addClass("active");
		//alert(document.activeElement);
		//document.activeElement.blur();
		$(item).children("a").blur();
	}

	function showMockSpace() {
		$(".mock-space").each(function() {
			$(this).removeClass("hidden");
			$(this).show();
		});

		$(".showMockSpaceBtn").hide();
	}

	function startMockTask() {
		var taskName = $(".task-mock-name").text();

		var valid = true;
		var inputs = {};
		$(".worker-task-mock-inputs-table").find(".morck-input-name").each(function(){
			var inputName = $(this).text().trim();
			var inputValue = $(".worker-task-mock-inputs-table").find(".morck-input-value."+inputName).val().trim();

			// console.log(inputName + ": " + inputValue);
			if(inputValue.length != 0) {
				inputs[inputName] = inputValue;
			} else if($(".worker-task-mock-inputs-table").find(".morck-input-value."+inputName).hasClass("required")) {
				$(".worker-task-mock-inputs-table").find(".morck-input-value-div."+inputName).addClass("control-group").addClass("error");
				$(".worker-task-mock-inputs-table").find(".morck-input-value-div."+inputName).find(".text-error").text("Cannot be empty");
				valid = false;
			}
		});
		
		if(!valid) {
			return;
		}
		
		$(".task-mock-results").html(syntaxJson("Loading..."));
		$.ajax({
		    type:"POST",
		    url:"/reparo/workflow/tasks/"+taskName+"/mock",
		    data: JSON.stringify(inputs),
		    contentType: "application/json",
		    beforeSend:function(){
		    },
		    success:function(data){
		    	if(data.status.statusCode == 200) {
		    		var outputName = $(".worker-task-mock-inputs-table").find(".morck-input-value.outputKey").val();
			    	if(outputName == undefined || outputName.trim().length == 0) {
			    		outputName=taskName+"_output";
			    	} else {
			    		outputName=outputName.trim();
			    	}

		    		var output = {};
		    		var outputValue = parseJson(data.result.result[0].taskExecutionResult.result);
		    		if(outputValue == null) {
		    			outputValue = data.result.result[0].taskExecutionResult.result;
		    		}
		    		output[outputName] = outputValue;

			    	$(".task-mock-results").html(syntaxJson(syntaxJsonString(output)));
		    	} else {
		    		var info = "<span>Error detected, please check the inputs and retry. Error message: </span><pre>" +  data.status.message + "</pre>";
		    		$(".task-mock-results").html(info);
		    		console.log(data.status.exceptionStack);
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    },
		    error: function(){
		    }
		 });
	}

	function encrypt() {
		var plain = {}
		plain['text'] = $("#plainTextToBeEncrypted").val();
		$.ajax({
		    type:"POST",
		    url:"/reparo/workflow/util/encrypt",
		    data: JSON.stringify(plain),
		    contentType: "application/json",
		    beforeSend:function(){
		    },
		    success:function(data){
		    	if(data.status.statusCode == 200) {
			    	$(".plainTextToEncryptedDiv").html(syntaxJson(data.result.result[0].result));
		    	} else {
		    		var info = "<span>Error detected, please check the inputs and retry. Error message: </span><pre>" +  data.status.message + "</pre>";
		    		$(".plainTextToEncryptedDiv").html(info);
		    	}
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

	function parseJson(data) {
		try {
			return JSON.parse(data);
		} catch (e) {
		}
		return null;
	}

	function syntaxJson(data) {
		try {
			var json = JSON.parse(data);
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return "<pre>"+json+"</pre>";
			}
		} catch (e) {
		}
		return "<pre>"+data+"</pre>";
	}
	
	function syntaxJsonString(data) {
		try {
			var json = data;
			if (typeof json != 'object') {
				json = JSON.parse(data);
			}
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return json;
			}
		} catch (e) {
		}
		return data;
	}

	function getQueryString(name) {
		var reg = new RegExp("(^|&)" + name + "=([^&]*)(&|$)", "i");
		var r = window.location.search.substr(1).match(reg);
		if (r != null)
			return unescape(r[2]);
		return null;
	}
</script>