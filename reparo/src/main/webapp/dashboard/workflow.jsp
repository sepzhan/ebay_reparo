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

.bs-docs-example.project:after {
	content: "Choose a project: ";
}

.bs-docs-example.workflow:after {
	content: "Choose a flow: ";
}

.bs-docs-example.diagram:after {
	content: "Diagram ";
}

.bs-docs-example.preview:after {
	content: "Preview ";
}

.bs-docs-example.description:after {
	content: "Description ";
}

.bs-docs-example.inputs:after {
	content: "Inputs ";
}

.bs-docs-example.configuration:after {
	content: "Configuration ";
}

.bs-docs-example.project-metadata:after {
	content: "Project Medadata ";
}

.bs-docs-example.draft:after {
	content: "Choose to edit ";
}

.tip {
	display: none;
	background-color: #f6f7f7;
	color: #333333;
	line-height: 18px;
	border: 1px solid #e1e3e2;
	padding: 5px;
	width: 680px;
	border-radius: 5px 5px 5px 5px;
	box-shadow: 2px 2px 2px 2px rgba(34, 25, 25, 0.2);
}

.task_highlight{
	height: 100px;
	width: 200px;
	position: absolute;
	border:4px solid #e1e3e2;
	border-radius:4px 4px 4px 4px;
	cursor:pointer;
	display:none;
	border-color:rgba(178,178,178,.75);
}

/* Splash style */
.splash {
  /* position: fixed; */
  z-index: 2000;
  background: white;
  color: gray;
  top: 0;
  bottom: 0;
  left: 0;
  right: 0;
  /* border: 1px solid; */
}
.splash-title {
  text-align: center;
  max-width: 500px;
  margin: 1% auto;
  padding: 10px;
}
.splash-title h1 {
  font-size: 26px;
}

.spinner {
  margin: 20px auto;
  width: 60px;
  height: 35px;
  text-align: center;
  font-size: 15px;
}
.spinner > div {
  background-color: #62cb31;
  height: 100%;
  width: 6px;
  display: inline-block;
  -webkit-animation: sk-stretchdelay 1.2s infinite ease-in-out;
  animation: sk-stretchdelay 1.2s infinite ease-in-out;
}
.spinner .rect2 {
  -webkit-animation-delay: -1.1s;
  animation-delay: -1.1s;
}
.spinner .rect3 {
  -webkit-animation-delay: -1s;
  animation-delay: -1s;
}
.spinner .rect4 {
  -webkit-animation-delay: -0.9s;
  animation-delay: -0.9s;
}
.spinner .rect5 {
  -webkit-animation-delay: -0.8s;
  animation-delay: -0.8s;
}
@-webkit-keyframes sk-stretchdelay {
  0%,
  40%,
  100% {
    -webkit-transform: scaleY(0.4);
  }
  20% {
    -webkit-transform: scaleY(1);
  }
}
@keyframes sk-stretchdelay {
  0%,
  40%,
  100% {
    transform: scaleY(0.4);
    -webkit-transform: scaleY(0.4);
  }
  20% {
    transform: scaleY(1);
    -webkit-transform: scaleY(1);
  }
}
</style>

<jsp:include page="navbar.jsp">
	<jsp:param name="header" value="workflow" />
</jsp:include>
<div class="resultdata">
	<div class="span11 workflow-box" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-tasks"></i> Workflow
		</div>
		<div class="box-table">
			<div class="content-inner">
				<%
					EntityResponse it = (EntityResponse) pageContext.findAttribute("it");
					String successMsg = it.getStatus().getMessage();
					String deploymentId = it.getResult().getMetadata().get("deploymentId");
					EntityResult result = (it == null
							? null
							: (it.getResult() == null || it.getResult().getResult() == null
									|| it.getResult().getTotalNum() == 0) ? null : it.getResult());
					int size = 0;
					if (result == null || result.getTotalNum() == 0) {
				%>
				No Workflow information available
				<%
					} else {
						int projectCount = 0;
						for (Entity entity : result.getResult()) {
							if (StringUtils.equalsIgnoreCase(entity.getType(), "Project")) {
								projectCount++;
							}
						}
				%>

				<div class="tabbable">
					<!-- Only required for left/right tabs -->
					<ul class="nav nav-tabs">
						<li class="active"><a href="#tab1" data-toggle="tab"
							onclick="this.blur();">Active Workflows</a></li>
						<li><a href="#tab2" data-toggle="tab" class="workspace-a"
							onclick="$(this).blur();">Drafts</a></li>
					</ul>
					<div class="tab-content" style="padding-bottom: 9px;">
						<div class="tab-pane active" id="tab1">
							<div class="bs-docs-example project">
								<div class="project-setting-1"
									style="float: right; padding-right: 10px;">
									<ul class="nav nav-pills" style="margin: 0 0 0 0">
										<li class="dropdown"><a class="btn dropdown-toggle"
											id="drop4" role="button" data-toggle="dropdown" href="#"><i
												class="icon-cog"></i> <b class="caret"></b> </a>
											<ul id="menu1" class="dropdown-menu pull-right" role="menu"
												aria-labelledby="drop4">
												<li role="presentation"><a data-toggle="modal" href="#"
													class="project-metadata-update" role="menuitem"
													tabindex="-1">Metadata</a></li>
											</ul></li>
									</ul>
								</div>
								<select class="form-control project-selector-workflowdef"
									onchange="projectSelectorWorkflowdefChange()"
									style="margin-top: 5px;">
									<%
										if (projectCount > 1) {
									%>
									<option value="ShowAllWorkflows">All Projects</option>
									<%
										}
									%>
									<%
										for (Entity entity : result.getResult()) {
												if (StringUtils.equalsIgnoreCase(entity.getType(), "Project")) {
													String id = entity.get("id");
													String name = entity.get("name");
													//String description = entity.get("description");
													//String enabled = entity.get("enabled");
													//String parentId = entity.get("parentId");
													//String domainId = entity.get("domainId");
									%>
									<option value="<%=StringUtils.defaultString(id)%>"><%=StringUtils.defaultString(name)%></option>
									<%
										}
											}
									%>
								</select>
								<div class="project-roles-workflowdef"
									style="margin: 0px 0px 15px 5px;">
									<%
										for (Entity entity : result.getResult()) {
												if (StringUtils.equalsIgnoreCase(entity.getType(), "Role")) {
													String roleId = entity.get("roleId");
													String roleName = entity.get("roleName");
													if (StringUtils.isNotBlank(roleName) && StringUtils.startsWith(roleName, "summer_")) {
														roleName = StringUtils.substringAfter(roleName, "summer_").toUpperCase();
													}
													String projectId = entity.get("scopeProjectId");
									%>
									<span
										class="label project-roles-workflowdef-label <%=StringUtils.defaultString(projectId)%>"
										style="margin-left: -5px; margin-right: 5px;"><%=StringUtils.defaultString(roleName)%></span>
									<%
										}
											}
									%>
								</div>
							</div>

							<div class="bs-docs-example workflow"
								style="padding: 40px 0 0 10px;">
								<div style="float: right; padding-right: 10px;">
									<ul class="nav nav-pills" style="margin: 0 0 0 0">
										<li class="dropdown"><a class="btn dropdown-toggle"
											id="drop4" role="button" data-toggle="dropdown" href="#"><i
												class="icon-cog"></i> <b class="caret"></b> </a>
											<ul id="menu1" class="dropdown-menu pull-right" role="menu"
												aria-labelledby="drop4">
												<li role="presentation"><a data-toggle="modal"
													href="#workflowIntializeModal" class="process-start"
													role="menuitem" tabindex="-1">Start</a></li>
												<li role="presentation"><a class="deployment-rollback"
													role="menuitem" tabindex="-1" href="#">Rollback</a></li>
												<li role="presentation"><a class="active_workflow_jobs"
													role="menuitem" tabindex="-1" href="#">Jobs</a></li>
												<li role="presentation" class="divider"></li>
												<li role="presentation"><a class="deployment-delete"
													role="menuitem" tabindex="-1" href="#">Delete</a></li>
											</ul></li>
									</ul>
									<form id="workflowForm" name="workflowForm"></form>
								</div>
								<ul class="nav nav-pills">
									<%
										for (Entity entity : result.getResult()) {
												if (StringUtils.equalsIgnoreCase(entity.getType(), "WorkflowDefinition")) {
													String processDefinitionName = StringUtils.isEmpty(entity.get("name"))
															? entity.get("key")
															: entity.get("name");

													String workflowDefId = entity.get("id");
													String workflowDefKey = entity.get("key");
													String workflowDeploymentId = entity.get("deploymentId");
													String workflowDefVersion = entity.get("version");
													String workflowDefDescription = entity.get("description");
													String workflowDefMetada = entity.get("metadata");
													String workflowDefProjectId = entity.get("projectId");
													if (workflowDefMetada != null) {
														workflowDefMetada = workflowDefMetada.replace("<", "&lt;").replace(">", "&gt;").replace("&",
																"&amp;");
													}
													if (StringUtils.isBlank(workflowDefMetada)) {
														workflowDefMetada = "{}";
													}

													if (StringUtils.isBlank(workflowDefProjectId)) {
														workflowDefProjectId = "";
													}
									%>

									<li
										class="process-definition-name-li <%=StringUtils.defaultString(workflowDefProjectId)%>"
										title="<%=StringUtils.defaultString(workflowDeploymentId)%>"
										onclick='selectWorkflowDefinition(this, "<%=StringUtils.defaultString(workflowDefId)%>","<%=StringUtils.defaultString(workflowDefKey)%>","<%=StringUtils.defaultString(workflowDefVersion)%>","<%=StringUtils.defaultString(workflowDefDescription)%>", <%=StringUtils.defaultString(workflowDefMetada)%>, "<%=StringUtils.defaultString(workflowDefProjectId)%>")'>
										<a href="javascript:{}"> <%=StringUtils.defaultString(processDefinitionName)%></a>
									</li>
									<%
										}
											}
									%>

								</ul>
							</div>

							<div class="bs-docs-example diagram">
								<span class="label deployment-version" style="margin-left: -5px">Version</span>
								&nbsp; <span class="label workflow-definition-project-id"
									style="margin-left: -5px">Project</span>
								&nbsp; <span class="label workflow-lastactivate" style="margin-left: -5px">Last activate at</span>
									<!-- <img
									style="margin-bottom: 30px;" alt="" id="diagramViewerImage"
									src="" /> -->
								<div class="splash" id="workflow_diagram_loading_dialog" >
									<div class="splash-title">
										<h1></h1>
										<p><!-- Please wait a moment -->Loading Diagram</p>
										<div class="spinner">
											<div class="rect1"></div>
											<div class="rect2"></div>
											<div class="rect3"></div>
											<div class="rect4"></div>
											<div class="rect5"></div>
										</div> 
									</div> 
								</div>
								
								<div id="diagramViewerContainer">
									<div id="diagramViewerDiv"></div>
									<div class="task_highlight" id="task_highlight"></div>
								</div>
							</div>

							<div class="bs-docs-example description">
								<div style="margin: 10px 0px 15px 10px;"
									class="workflow-definition-description">
									<span>No description found.</span>
								</div>
							</div>

							<div class="bs-docs-example inputs">
								<table class="table table-condensed workflow-inputs-table">
									<tbody>
										<tr>
											<td style="border: 0px;">No inputs found</td>
										</tr>
									</tbody>
								</table>
							</div>

							<div class="bs-docs-example configuration">
								<table
									class="table table-condensed workflow-configuration-table">
									<tbody>
										<tr>
											<td style="border: 0px;">No configuration found</td>
										<tr>
									</tbody>
								</table>
							</div>

							<div class="bs-docs-example project-metadata">
								<table class="table table-condensed project-metadata-table">
									<tbody>
										<tr>
											<td style="border: 0px;">No project metadata found</td>
										</tr>
									</tbody>
								</table>
							</div>

							<div>
								<div style="min-height: 30px; padding: 5px 0px 5px 0px;">
									<a data-toggle="modal" href="#workflowIntializeModal" onclick="return true;" 
										class="btn span2">Start Workflow</a>
								</div>

							</div>
						</div>
						<div class="tab-pane" id="tab2" style="min-height: 300px">
							<!-- <span class="label" style="margin-bottom: 8px">Choose to edit:</span> -->
							<div class="bs-docs-example project">
								<select class="form-control project-selector-model"
									onchange="projectSelectorModelChange()"
									style="margin-top: 5px;">
									<%
										if (projectCount > 1) {
									%>
									<option value="ShowAllWorkflows">All Projects</option>
									<%
										}
									%>
									<%
										for (Entity entity : result.getResult()) {
												if (StringUtils.equalsIgnoreCase(entity.getType(), "Project")) {
													String id = entity.get("id");
													String name = entity.get("name");
													//String description = entity.get("description");
													//String enabled = entity.get("enabled");
													//String parentId = entity.get("parentId");
													//String domainId = entity.get("domainId");
									%>
									<option value="<%=StringUtils.defaultString(id)%>"><%=StringUtils.defaultString(name)%></option>
									<%
										}
											}
									%>
								</select>
								<div class="project-roles-model"
									style="margin: 0px 0px 15px 5px;">
									<%
										for (Entity entity : result.getResult()) {
												if (StringUtils.equalsIgnoreCase(entity.getType(), "Role")) {
													String roleId = entity.get("roleId");
													String roleName = entity.get("roleName");
													if (StringUtils.isNotBlank(roleName) && StringUtils.startsWith(roleName, "summer_")) {
														roleName = StringUtils.substringAfter(roleName, "summer_").toUpperCase();
													}
													String projectId = entity.get("scopeProjectId");
									%>
									<span
										class="label project-roles-model-label <%=StringUtils.defaultString(projectId)%>"
										style="margin-left: -5px; margin-right: 5px;"><%=StringUtils.defaultString(roleName)%></span>
									<%
										}
											}
									%>
								</div>
							</div>

							<div class="bs-docs-example draft"
								style="padding: 40px 0 0 10px;">
								<div class="model-setting"
									style="float: right; padding-right: 10px;">
									<ul class="nav nav-pills" style="margin: 0 0 0 0">
										<li class="dropdown"><a class="btn dropdown-toggle"
											id="drop4" role="button" data-toggle="dropdown" href="#">
												<i class="icon-cog"></i> <b class="caret"></b>
										</a>
											<ul id="menu1" class="dropdown-menu pull-right" role="menu"
												aria-labelledby="drop4">
												<li role="presentation"><a class="model-new"
													data-toggle="modal" href="#createModelModal"
													role="menuitem" tabindex="-1" href="#">New...</a></li>
												<li role="presentation"><a class="model-edit"
													role="menuitem" tabindex="-1" href="#">Edit...</a></li>
												<li role="presentation"><a class="model-clone"
													role="menuitem" tabindex="-1" href="#">Clone</a></li>
												<li role="presentation"><a class="model-deploy"
													role="menuitem" tabindex="-1" href="#">Activate</a></li>
												<li role="presentation" class="divider"></li>
												<li role="presentation"><a class="model-import"
													role="menuitem" tabindex="-1" data-toggle="modal"
													href="#importModelModal">Import...</a></li>
												<li role="presentation"><a class="model-download"
													role="menuitem" tabindex="-1" href="#">Export...</a></li>
												<li role="presentation" class="divider"></li>
												<li role="presentation"><a class="model-delete"
													role="menuitem" tabindex="-1" href="#">Delete</a></li>
											</ul></li>
									</ul>
									<form id="modelForm" name="modelForm"></form>
								</div>


								<div>
									<ul class="nav nav-pills">
										<%
											for (Entity entity : result.getResult()) {
													if (StringUtils.equalsIgnoreCase(entity.getType(), "Model")) {
														String modelName = StringUtils.isEmpty(entity.get("name"))
																? entity.get("key")
																: entity.get("name");

														String modelId = entity.get("id");
														String modelKey = entity.get("key");
														String modelProjectId = entity.get("projectId");
														String modelLastUpdate = entity.get("lastUpdateTime");
										%>

										<li
											class="process-model-name-li <%=StringUtils.defaultString(modelProjectId)%>"
											title="<%=StringUtils.defaultString(modelId)%>"
											onclick="selectModelDefinition(this, '<%=StringUtils.defaultString(modelId)%>', '<%=StringUtils.defaultString(modelName)%>', '<%=StringUtils.defaultString(modelProjectId)%>', '<%=StringUtils.defaultString(modelLastUpdate)%>')">
											<a href="javascript:{}"> <%=StringUtils.defaultString(modelName)%></a>
										</li>
										<%
											}
												}
										%>

									</ul>


								</div>


							</div>

							<div class="bs-docs-example preview">
								<span class="label model-project-id" style="margin-left: -5px">Project</span>
								&nbsp; <span class="label workflow-lastupdate" style="margin-left: -5px">Last update at</span> <br />
								<img style="margin-bottom: 30px;" alt=""
									id="diagramViewerModelImage" src="" />
							</div>

						</div>
					</div>
				</div>


				<%
					}
				%>

			</div>
		</div>

	</div>
</div>
<%@include file="../apifooter.jsp"%>


<!-- sample modal content -->
<div id="workflowIntializeModal" class="modal hide fade" tabindex="-1"
	role="dialog" aria-labelledby="myModalLabel" aria-hidden="true">
	<div class="modal-header">
		<button type="button" class="close" data-dismiss="modal"
			aria-hidden="true">&times;</button>
		<h3 id="workflowIntializeModalLabel">Start Workflow</h3>
	</div>
	<div class="modal-body">
<!-- 		<div style="margin: -20px 0 0 0; padding: 0 0 10px 0;">
			<h6>Enter the necessary inputs</h6>
		</div> -->

		<form id="startWorkflowForm" name="startProcessForm"
			class="form-horizontal" method="post">
			<div class="control-group">
				<label class="control-label" style="width: 100px" for="workflowDefKey">Workflow
					Name</label>
				<div class="controls" style="margin-left: 120px">
					<input type="text" id="processDefinitionKey"
						name="processDefinitionKey" class="span4 process-definition-key"
						placeholder="Process key" readonly>
				</div>
			</div>

			<div class="control-group">
				<label class="control-label" style="width: 100px" for="workflowDefProjectId">Project
					Name</label>
				<div class="controls" style="margin-left: 120px">
					<select id="workflowDefProjectId" name="workflowDefProjectId"
						class="span4 form-control project-selector-start" disabled>
						<%
							if (result != null && result.getTotalNum() > 0) {
								for (Entity entity : result.getResult()) {
									if (StringUtils.equalsIgnoreCase(entity.getType(), "Project")) {
										String id = entity.get("id");
										String name = entity.get("name");
						%>
						<option value="<%=StringUtils.defaultString(id)%>"><%=StringUtils.defaultString(name)%></option>
						<%
							}
								}
							}
						%>
					</select>
				</div>
			</div>

			<div class="control-group">
				<label class="control-label" style="width: 100px" for="processInputs">Inputs</label>
				<div class="controls" style="margin-left: 120px">
					<textarea rows="6" class="span4 process-definition-inputs"
						id="processInputs" name="processInputs"
						placeholder="Inputs in Json Format">{}</textarea>
				</div>
			</div>
		</form>

	</div>
	<div class="modal-footer">
		<button class="btn" data-dismiss="modal">Cancel</button>
		<button class="btn btn-primary" onclick="start()">Start</button>
	</div>
</div>

<!-- sample modal content -->
<div id="createModelModal" class="modal hide fade" tabindex="-1"
	role="dialog" aria-labelledby="myModalLabel" aria-hidden="true">
	<div class="modal-header">
		<button type="button" class="close" data-dismiss="modal"
			aria-hidden="true">&times;</button>
		<h3 id="intializeModalLabel">Create Model</h3>
	</div>
	<div class="modal-body">

		<form id="createModelForm" name="createModelForm"
			class="form-horizontal" method="post">
			<div class="control-group">
				<label class="control-label" style="width: 100px" for="inputName">Name</label>
				<div class="controls" style="margin-left: 120px">
					<input type="text" class="span4" name="modelName" id="modelName"
						placeholder="Model Name" required><span>&nbsp;*</span>
				</div>
			</div>
			<div class="control-group">
				<label class="control-label" style="width: 100px" for="inputName">Project Name</label>
				<div class="controls" style="margin-left: 120px">
					<select class="form-control project-selector-model-create">
						<%
							if (result != null && result.getTotalNum() > 0) {
								for (Entity entity : result.getResult()) {
									if (StringUtils.equalsIgnoreCase(entity.getType(), "Project")) {
										String id = entity.get("id");
										String name = entity.get("name");
						%>
						<option value="<%=StringUtils.defaultString(id)%>"><%=StringUtils.defaultString(name)%></option>
						<%
							}
								}
							}
						%>
					</select>

				</div>
			</div>


			<div class="control-group">
				<label class="control-label" style="width: 100px" for="modelDescription">Description</label>
				<div class="controls" style="margin-left: 120px">
					<textarea name="modelDescription" id="modelDescription" rows="5"
						class="span4" placeholder="Model Description"></textarea>
				</div>
			</div>
		</form>
	</div>
	<div class="modal-footer">
		<button class="btn" data-dismiss="modal">Cancel</button>
		<button class="btn btn-primary" onclick="createModel();">Create</button>
	</div>
</div>


<!-- import model modal content -->
<div id="importModelModal" class="modal hide fade" tabindex="-1"
	role="dialog" aria-labelledby="myModalLabel" aria-hidden="true">
	<div class="modal-header">
		<button type="button" class="close" data-dismiss="modal"
			aria-hidden="true">&times;</button>
		<h3 id="importModalLabel">Import model from DSL or BPMN file</h3>
	</div>
	<div class="modal-body">
		<form id="importModelForm" name="importModelForm"
			class="form-horizontal" action="" method="post" onsubmit="return validateModelFileForm();" enctype="multipart/form-data">
			<div class="control-group">
				<label class="control-label" style="width: 100px" for="inputName">Project Name</label>
				<div class="controls" style="margin-left: 120px">
					<select class="form-control project-selector-model-import">
						<%
							if (result != null && result.getTotalNum() > 0) {
								for (Entity entity : result.getResult()) {
									if (StringUtils.equalsIgnoreCase(entity.getType(), "Project")) {
										String id = entity.get("id");
										String name = entity.get("name");
						%>
						<option value="<%=StringUtils.defaultString(id)%>"><%=StringUtils.defaultString(name)%></option>
						<%
							}
								}
							}
						%>
					</select>

				</div>
			</div>
			
			<div class="control-group">
				<h4>File</h4>
				<div>
					<input type="file" id="model-file" name="model-file" onchange="validateFile(this)">
				</div>
			</div>
			<div class="control-group">
				<h4>Type</h4>
				<div>
					<select id="fileType" name="fileType" disabled>
						<!-- <option value="dsl">DSL Json File</option> -->
						<!-- <option value="bpmn">Bpmn Xml File</option> -->
						<option value="json">Json File</option>
						<option value="notsupport">Not Supported File</option>
					</select>
				</div>
			</div>
		</form>
	</div>
	<div class="modal-footer">
		<button class="btn" data-dismiss="modal">Cancel</button>
		<button id="import-file-btn" class="btn btn-primary"
			onclick="importModel();" disabled>Import</button>
	</div>
</div>

<!-- project metadata modal content -->
<div id="showProjectMetadataModal" class="modal hide fade" tabindex="-1"
	role="dialog" aria-labelledby="myModalLabel" aria-hidden="true"
	style="width: 800px;">
	<div class="modal-header">
		<button type="button" class="close" data-dismiss="modal"
			aria-hidden="true">&times;</button>
		<h3>Project Metadata</h3>
		<span class="label project-metadata-project-name">metadata</span> <span
			class="label project-metadata-project-id" style="margin-left: 2px;">metadata</span>
	</div>
	<div class="modal-body">
		<button type="button" class="btn project-metadata-edit-btn"
			style="margin-top: -5px; margin-bottom: 10px;"
			onclick="startEditProjectMetadata();">
			<i class="icon-pencil" style="margin-left: -5px; margin-right: 5px"></i>Edit
		</button>
		<button type="button" class="btn project-metadata-view-btn hidden"
			style="margin-top: -5px; margin-bottom: 10px;"
			onclick="viewProjectMetadata();">
			<i class="icon-th-large" style="margin-left: -5px; margin-right: 5px"></i>Back
			to View
		</button>
		<button type="button" class="btn project-metadata-reset-btn hidden"
			style="margin-top: -5px; margin-bottom: 10px;"
			onclick="resetEditView();">
			<i class="icon-repeat" style="margin-left: -5px; margin-right: 5px"></i>Reset
		</button>
		
		<div class="alert project-metadata-edit-alert-error hidden">
<!-- 			<button type="button" class="close" data-dismiss="alert">&times;</button>
 -->			<span class="project-metadata-edit-alert-error-message"></span>
		</div>

		<div class="thumbnail project-metadata-view-div">
			<table class="table table-condensed project-metadata-table">
				<tbody>
					<tr>
						<td style="border: 0px;">No project metadata found</td>
					</tr>
				</tbody>
			</table>
		</div>

		<div class="thumbnail project-metadata-edit-div hidden">
			<table
				class="table table-condensed table-hover project-metadata-edit-table">
				<tbody>

				</tbody>
			</table>
			<i class="icon-plus" style="margin: -10px 5px 0px 5px"
				onclick="newProjectMetadataItem()"></i>
		</div>

		<span class="label project-metadata-src-label"
			style="margin-left: -5px; margin-right: 5px; display: none"></span> <span
			class="label project-metadata-edit-init-label"
			style="margin-left: -5px; margin-right: 5px; display: none"></span>
	</div>
	<div class="modal-footer">
		<button class="btn" data-dismiss="modal">Cancel</button>
		<button class="project-metadata-ok-btn btn btn-primary"
			onclick="return false;" data-dismiss="modal">OK</button>
		<button class="project-metadata-update-btn btn btn-primary hidden"
			onclick="updateProjectMetadata();">Update</button>
	</div>
</div>

<div id="tooltip" class="tip"></div>

<script type="text/javascript">

	//Record for diagram
	var diagramOriginWidth = 0;
	var diagramOriginHeight = 0;
	var lastHighlightedTaskKey = '';
	var lastHighlightedTaskInfo = null;

	$(document).ready(function() {
		try {
			var message = getQueryString("message");
			if (message != null && message.length > 0) {
				console.log("message "+message);
				handleSuccess(message.replace(/\+/g, " "));
			}
		} catch (e) {
			console.log(e)
		}
		try {
			var errorMessage = getQueryString("errorMessage");
			if (errorMessage != null && errorMessage.length > 0) {
				console.log("errorMessage "+errorMessage);
				handleError(errorMessage.replace(/\+/g, " "));
			}
		} catch (e) {
			console.log(e)
		}

		

		if (window.location.hash == "#workspace") {
			$(".workspace-a").click();
		}

		var modelId = getQueryString("modelId");
		if (modelId == null || modelId.length == 0) {
			$(".process-model-name-li:first").click();
		} else {
			$(".process-model-name-li").each(function() {
				if (this.title == modelId) {
					$(this).click();
				}
			});
		}
		if($(".project-selector-workflowdef")[0].options.length != 1) {
			$(".project-roles-workflowdef-label").each(function() {
				$(this).hide();
			});
		}
		if($(".project-selector-model")[0].options.length != 1) {
			$(".project-roles-model-label").each(function() {
				$(this).hide();
			});
		}
		
		$('#showProjectMetadataModal').css({
		    'min-width':'1150px',
		    'margin-left': function () {
		       return -($(this).width() / 2);
		    }
		});
		
		var deploymentId = getQueryString("deploymentId");
		if(deploymentId == null){
			deploymentId = '<%=deploymentId%>';
		}
		if (deploymentId == null || deploymentId.length == 0) {
			$(".process-definition-name-li:first").click();
		} else {
			$(".process-definition-name-li").each(function() {
				if (this.title == deploymentId) {
					$(this).click();
				}
			});
		}
		
		
		
		// $('#showProjectMetadataModal').addClass("span12");
		
		$(window).resize(function() {
			if(diagramOriginWidth  != 0 && diagramOriginHeight != 0) {
				try {
					// console.log($("#jobDiagramImgContainer").width(), $("#jobDiagramImgContainer").height());
					var height = diagramOriginHeight * $("#diagramViewerContainer").width() / diagramOriginWidth;
					if(height > diagramOriginHeight) {
						height = diagramOriginHeight;
					}
					var width = diagramOriginWidth * height / diagramOriginHeight;
					$("#diagramViewerDiv").css("height", height+'px').css("width", width+'px');
				} catch(e) {
				}
			}
		});
		
		window.addEventListener('load', function () {
			var deploymentId = getQueryString("deploymentId");
			if(deploymentId == null){
				deploymentId = '<%=deploymentId%>';
			}
	        if(deploymentId == '580953212' || deploymentId == '580953216'){
	        	var json = document.getElementsByClassName("span4 process-definition-inputs");
	        	json[0].value = '{\n"hostname":"",\n"ticketnumber":"",\n"email":"<%=it.getUser()%>@ebay.com,DL-eBay-zstore-oncall-alerts@ebay.com,DL-eBay-Ops-BreakFix-Services@ebay.com,DL-eBay-Ops-DCTS-HWRemediation@ebay.com"\n}';
	        	
				var x = document.getElementsByClassName("btn span2");
				//alert(x[0]);
				x[0].click();
			}
		})
		
	});
	
	

	function selectWorkflowDefinition(item, workflowDefId, workflowDefKey,
			workflowDefVersion, workflowDefDescription, workflowDefMetada, workflowDefProjectId) {
		// Setting
		$(".deployment-delete")
				.off()
				.click(
						function() {
							var result = confirm("Do you want to delete workflow ["
									+ workflowDefKey + "]?");
							if (result == true) {
								$("#workflowForm").attr(
										'action',
										"/reparo/workflow/project/"+workflowDefProjectId+"/workflowdef/"
												+ workflowDefKey
												+ "/delete?output=json");
								$("#workflowForm").attr('method', "post");
								$("#workflowForm").submit();
							}
						});

		$(".deployment-rollback")
				.off()
				.click(
						function() {
							var result = confirm("Do you want to rollback workflow ["
									+ workflowDefId + "]?");
							if (result == true) {
								$("#workflowForm").attr(
										'action',
										"/reparo/workflow/project/"+workflowDefProjectId+"/workflowdef/"
												+ workflowDefId
												+ "/rollback?output=json");
								$("#workflowForm").attr('method', "post");
								$("#workflowForm").submit();
							}
						});

		// Version deployment-version
		$(".deployment-version").text('Version: ' + workflowDefVersion);
		$(".workflow-definition-project-id").text('Project: ' + workflowDefProjectId);
		try {
			$(".workflow-definition-project-id").text("Project: "+ $(".project-selector-workflowdef option[value="+ workflowDefProjectId + "]").text());
		} catch (err) {
		}
        if(workflowDefMetada!=null && workflowDefMetada.hasOwnProperty("deployment")){
            var deployment = workflowDefMetada.deployment;
            var activateMsg = '';
            if(deployment.hasOwnProperty("deploymentDate")&&(deployment.hasOwnProperty("user")&&deployment.user.length>0)){
				activateMsg = 'Last Actived By '+deployment.user+ ' on '+deployment.deploymentDate;
			}else if(deployment.hasOwnProperty("deploymentDate")){
				activateMsg = 'Last Actived on '+deployment.deploymentDate;
            }else if(deployment.hasOwnProperty("user")&&deployment.user.length>0){
                activateMsg = 'Last Actived By '+deployment.user;
			}
			if(activateMsg.length>0){
                $(".workflow-lastactivate").text(activateMsg);
                $(".workflow-lastactivate").show();
			}else{
                $(".workflow-lastactivate").hide();
            }
        }else{
            $(".workflow-lastactivate").hide();
        }

		// Diagram
		var src = "/reparo/workflow/project/"+workflowDefProjectId+"/workflowdef/" + workflowDefId + "/diagram";
		// $("#diagramViewerImage").attr("src", src);
		
		//diagramViewerContainer
		//diagramViewerDiv
		$("#workflow_diagram_loading_dialog").css("display","block");
		$("#diagramViewerDiv").css("background","");
		$("#diagramViewerDiv").css("height","0px");
		$("#diagramViewerDiv").off();
		diagramOriginWidth = 1;
		diagramOriginHeight = 1;
		$("<img/>").attr("src", src).load(function() {
			diagramOriginWidth = this.width;
			diagramOriginHeight = this.height;
			
			var height = diagramOriginHeight * $("#diagramViewerContainer").width() / diagramOriginWidth;
			if(height==0){
                var height = diagramOriginHeight * $("#diagramViewerDiv").width() / diagramOriginWidth;
			}

			if(height > diagramOriginHeight) {
				height = diagramOriginHeight;
			}
			var width = diagramOriginWidth * height / diagramOriginHeight;
			
			$("#diagramViewerDiv")
			.css("height", height+'px')
			.css("width", width+'px')
			.css("background","url(" + src + ") no-repeat")
			.css("background-size", "100% 100%");
			
			$("#workflow_diagram_loading_dialog").css("display","none");
		});
		
		/* $("<img/>").attr("src", src).load(function() {
			diagramOriginWidth = this.width;
			diagramOriginHeight = this.height;
		}); */

		// Modal Form
		$("#workflowIntializeModal").find(".process-definition-key")
				.val(workflowDefKey);
		$("#workflowIntializeModal").find(".project-selector-start").val(workflowDefProjectId);
		

		// Description
		if (workflowDefDescription.length != 0) {
			$(".workflow-definition-description").html(workflowDefDescription);
		} else {
			$(".workflow-definition-description").html("No description found");
		}

		// Inputs
		$(".workflow-inputs-table").find("tbody").html("");
		if (workflowDefMetada != null && workflowDefMetada.length != 0 && workflowDefMetada.inputs != null && workflowDefMetada.inputs.length > 0) {
			// Inputs
			$(".workflow-inputs-table")
					.find("tbody")
					.append(
							"<tr><td style=\"border:0px;\" width=\"10%\">Name</td><td style=\"border:0px;\" width=\"10%\">Type</td><td style=\"border:0px;\" width=\"10%\">Required</td><td style=\"border:0px;\">Description</td></tr>");
			$.each(workflowDefMetada.inputs, function(index, inputInfo) {
				var info = "<tr><td>" + inputInfo.id + "</td><td>"
						+ inputInfo.type + "</td><td>" + inputInfo.required
						+ "</td><td>" + inputInfo.description + "</td></tr>";
				$(".workflow-inputs-table").find("tbody").append(info);
			});
		} else {
			$(".workflow-inputs-table")
			.find("tbody")
			.append(
					"<tr><td style=\"border:0px;\">No inputs found</td></tr>");
		}

		// Configuration
		$(".workflow-configuration-table").find("tbody").html("");
		if (workflowDefMetada != null && workflowDefMetada.length != 0 && workflowDefMetada.configuration != null && workflowDefMetada.configuration.length > 0) {
			$(".workflow-configuration-table")
			.find("tbody")
			.append(
					"<tr><td class='span2' style=\"border:0px;\">Name</td><td class='span3' style=\"border:0px;\">Description</td><td class='span1' style=\"border:0px;\">Type</td><td class='span6' style=\"border:0px;\">Value</td></tr>");
			$.each(workflowDefMetada.configuration, function(index, configInfo) {
				var value = configInfo.value;
				try {
					if(isJson(value)) {
						value = syntaxJson(value);
					}
				} catch(e) {
				}

				var info = "<tr><td>" + configInfo.id + "</td><td>"
						+ configInfo.description+ "</td><td>"
						+ configInfo.type + "</td><td style='word-wrap:break-word; word-break:break-all;'><div style='margin:0px;padding:0px;max-height:300px;overflow:hidden;cursor:pointer;' onclick='showMore(this)'>" + value + "</div></td></tr>";
				$(".workflow-configuration-table").find("tbody").append(info);
			});
		} else {
			$(".workflow-configuration-table")
			.find("tbody")
			.append("<tr><td style=\"border:0px;\">No configuration found</td><tr>");
		}
		
		// Project Metadata
		var prjId = $(".project-metadata-project-id").text();
		if(prjId != workflowDefProjectId)
			loadProjectMetadata(workflowDefProjectId, null);

		// UI
		$(".process-definition-name-li").each(function() {
			$(this).removeClass("active");
		});
		$(item).addClass("active");
		//alert(document.activeElement);
		//document.activeElement.blur();
		$(item).children("a").blur();
		
		//task clicked in the workflow diagram
		loadPositions(workflowDefProjectId, workflowDefId);
		$("#tooltip").css("display","none");
		$(".task_highlight").css("display","none");
		$(".active_workflow_jobs").attr("href","/reparo/jobs?jobname=WorkflowJob&jobAliasName="+workflowDefKey);


        if(workflowDefMetada!=null && workflowDefMetada.hasOwnProperty("deployment")){
            if(deployment.hasOwnProperty("model")&&deployment.model.length>0){
                var modelItem = $("li[title="+deployment.model+"]");
                modelItem.click();
            }
        }
        
	}
	
	function clearWorkflowDefinitionSelection() {
		// Setting
		$(".deployment-delete").off();
		$(".deployment-rollback").off();

		// Version deployment-version
		$(".deployment-version").text('');
		$(".workflow-definition-project-id").text('');

		// Diagram
		// $("#diagramViewerImage").attr("src", "");
		$("#diagramViewerDiv").css("background","");
		$("#diagramViewerDiv").css("height","0px");
		$("#diagramViewerDiv").off();
		$("#task_highlight").off();

		// Modal Form
		$("#workflowIntializeModal").find(".process-definition-key").val("");

		// Description
		$(".workflow-definition-description").html("");

		// Inputs
		$(".workflow-inputs-table").find("tbody").html("");

		// Configuration
		$(".workflow-configuration-table").find("tbody").html("");

		// UI
		$(".process-definition-name-li").each(function() {
			$(this).removeClass("active");
		});

		$("#tooltip").css("display","none");
		$(".task_highlight").css("display","none");
		$(".active_workflow_jobs").attr("href","#"); 
	}

	function showMore(item) {
		$(item).css({
	        "overflow": "auto", "cursor":"auto"
	    });
	}

	function selectModelDefinition(item, modelId, modelName, modelProjectId, modelLastUpdateTime) {
		$(".model-project-id").text('Project: ' + modelProjectId);
		try {
			$(".model-project-id").text("Project: "+ $(".project-selector-model option[value="+ modelProjectId + "]").text());
		} catch (err) {
		}
		$(".workflow-lastupdate").text('Last updated at '+modelLastUpdateTime);

		$(".model-setting .model-edit").attr('href',
				"/reparo/workflow/project/"+modelProjectId+"/model/" + modelId + "/edit");

		$(".model-setting .model-deploy").off().click(
				function() {
					var result = confirm("Do you want to deploy model "+modelName+"[" + modelId + "]?");
					if (result == true) {
						$("#modelForm").attr(
								'action',
								"/reparo/workflow/project/"+modelProjectId+"/model/" + modelId
										+ "/deploy?output=json");
						$("#modelForm").attr('method', "post");
						$("#modelForm").submit();
					}
				});

		$(".model-setting .model-download").attr('href',
				"/reparo/workflow/project/"+modelProjectId+"/model/" + modelId + "/export/json");

		$(".model-setting .model-delete").off().click(
				function() {
					var result = confirm("Do you want to delete model "+modelName+"[" + modelId + "]?");
					if (result == true) {
						$("#modelForm").attr(
								'action',
								"/reparo/workflow/project/"+modelProjectId+"/model/" + modelId
										+ "/delete?output=json");
						$("#modelForm").attr('method', "post");
						$("#modelForm").submit();
					}
				});
		$(".model-setting .model-clone").off().click(
			function() {
				var result = confirm("Do you want to clone model "+modelName+"[" + modelId + "]?");
				if (result == true) {
					$("#modelForm").attr(
							'action',
							"/reparo/workflow/project/"+modelProjectId+"/model/" + modelId
									+ "/clone?output=json");
					$("#modelForm").attr('method', "post");
					$("#modelForm").submit();
				}
			});

		// Diagram
		// diagramViewerModelImage
		var src = "/reparo/workflow/project/"+modelProjectId+"/model/" + modelId + "/diagram?m="+Math.random();
		$("#diagramViewerModelImage").attr("src", src);

		// UI
		$(".process-model-name-li").each(function() {
			$(this).removeClass("active");
		});
		$(item).addClass("active");
		//alert(document.activeElement);
		//document.activeElement.blur();
		$(item).children("a").blur();


		var potentialSelectedWf = $("li:contains('"+modelName+"')").filter('.process-definition-name-li');
		for(var i=0 ; i<potentialSelectedWf.length ; i++){
		    var wf = potentialSelectedWf[i];
		    if(wf.children[0].text.trim()==modelName){
                if(!wf.classList.contains('active')){
                    wf.click();
				}
			}
		}
	}

	function clearWorkflowModelSelection() {
		$(".model-project-id").text('');

		$(".model-setting .model-edit").attr('href', "#");

		$(".model-setting .model-deploy").off();

		$(".model-setting .model-download").attr('href', "#");

		$(".model-setting .model-delete").off();
		
		$(".model-setting .model-clone").off();

		// Diagram
		$("#diagramViewerModelImage").attr("src", "");

		// UI
		$(".process-model-name-li").each(function() {
			$(this).removeClass("active");
		});

		$("#tooltip").css("display","none");
		$(".task_highlight").css("display","none");
	}

	function selectWorkflowProject(item,id,name,description,enabled) {
		// UI
		$(".workflow-project-name-li").each(function() {
			$(this).removeClass("active");
		});
		$(item).addClass("active");
		//alert(document.activeElement);
		//document.activeElement.blur();
		$(item).children("a").blur();
	}

	function start() {
		var projectId = $("#workflowIntializeModal").find(".project-selector-start").val();
		$("#startWorkflowForm").attr("action", "/reparo/workflow/project/"+projectId+"/workflow/start");
		$("#startWorkflowForm").attr("method", "POST");
		$("#startWorkflowForm").submit();

		$('#workflowIntializeModal').modal('hide');
		handleSuccess("Initiating workflow job with user input, please wait one moment...");
		$('body').addClass('loading');
	}

	function createModel() {
		if (jQuery.trim($("#modelName").val()).length == 0) {
			alert("Model name is empty!");
			$("#modelName").val("");
			return;
		}
		var projectId = $("#createModelModal").find(".project-selector-model-create").val();
		$("#createModelForm").attr("action", "/reparo/workflow/project/"+projectId+"/model");
		$("#createModelForm").submit();
	}

	function getQueryString(name) {
		var reg = new RegExp("(^|&)" + name + "=([^&]*)(&|$)", "i");
		var r = window.location.search.substr(1).match(reg);
		if (r != null)
			return unescape(r[2]);
		return null;
	}

	function loadPositions(workflowDefProjectId, workflowDefId) {
		try {
			if(!navigator.userAgent.toLowerCase().indexOf('chrome')) {
				console.log('Only chrome is supported for the tips of tasks.');
				return;
			}
		} catch(e) {}

		$("#diagramViewerDiv").off();
		
		$("#task_highlight").off();
		try{
			var url = "/reparo/workflow/project/"+workflowDefProjectId+"/workflowdef/"+workflowDefId+"/json?output=json";
			$.get(url,function(data){
				var taskPositions = data.result.result;
				mouseDownEvent(taskPositions);
				mouseMoveEvent(taskPositions);
			});
		}catch (e) {
		  console.log(e);
		}
	}

	function retrieveTaskKeyAndName(event,tasks, radio){    
        var oDiv; 
        var mousePosition = new MousePosition();
        oDiv= $("#diagramViewerDiv") ;
        var x = mousePosition.getRelativeX(event, oDiv);
        var y = mousePosition.getRelativeY(event, oDiv) + $(window).scrollTop();
        
        var taskShow = null;
        $.each(tasks,function(index,task){
        	if(task.upperleftX*radio <= x && x <= task.lowerrightX*radio && task.upperleftY*radio<=y && y<=task.lowerrightY*radio){
        		taskShow = task;
        		return false;
        	}
        });
        
        return taskShow;
	}
	
	function mouseMoveEvent(taskPositions){
		   $("#diagramViewerDiv").mousemove(function(e){
			   try {
				   var radio = 1;
				   if(diagramOriginWidth != 0) {
					   radio = $(this).width()/diagramOriginWidth;
				   }

					if(null == taskPositions){
						return;
					}
					var taskShow = retrieveTaskKeyAndName(e, taskPositions, radio);
					if(null == taskShow){
						$(".task_highlight").css("display","none");
						lastHighlightedTaskKey = '';
						lastHighlightedTaskInfo = null;
						return;
					}
					
					var taskKey = taskShow.taskKey;
					var taskName = taskShow.taskName;
					var upperleftX = taskShow.upperleftX;
					var upperleftY = taskShow.upperleftY;
					var lowerrightX = taskShow.lowerrightX;
					var lowerrightY = taskShow.lowerrightY;

					if(lastHighlightedTaskKey != taskKey) {
						// console.log(taskShow);
						lastHighlightedTaskKey = taskKey;
						lastHighlightedTaskInfo = taskShow;

						//var positionX=e.pageX-$(this).offset().left;
					    //var positionY=e.pageY-$(this).offset().top;

						$(".task_highlight")
						.css("left", $(this).position().left + upperleftX * radio -2 +"px")
						.css("top", $(this).position().top + upperleftY * radio -2 +"px")
						.css("width", (lowerrightX - upperleftX) * radio -3+ "px")
						.css("height", (lowerrightY - upperleftY) * radio -3 + "px")
						.css("display","block");
					}
			   } catch(e) {
				   console.log(e);
			   }
		   });
	   }

	function mouseDownEvent(taskPositions){
		$("#diagramViewerDiv").mousedown(function(e){
			$("#tooltip").css("display","none");
		});
		$(".task_highlight").mousedown(function(e){
			if(e.which != 1) {
				return false;
			}
			
			if(null == taskPositions){
				return;
			}
			
			var radio = 1;
		    if(diagramOriginWidth != 0) {
			    radio = $(this).width()/diagramOriginWidth;
		    }
			   
			var taskShow = lastHighlightedTaskInfo;
			if(null == taskShow){
				$("#tooltip").css("display","none");
				return;
			}
			
			var taskKey = taskShow.taskKey;
			var taskName = taskShow.taskName;
			
			
			if(null != taskKey && '' != taskKey){
				var showPanel;
				var pos = taskKey.lastIndexOf("-");
				if(pos > 0){
					taskKey = taskKey.substring(0,pos);
				}
				
				$("#tooltip").empty(); 
				var taskFormProperties = taskShow.formProperties;
				if(taskFormProperties.length == 0){
					showPanel = '<div><div class="modal-header"><button type="button" class="close" onclick="closeTaskDesc()" aria-hidden="true">x</button><h4>'+taskName+' ('+taskKey+')</h4></div>'+
					'<span>No properties found</span></div>';
				}else{
					showPanel = '<div><div class="modal-header"><button type="button" class="close" onclick="closeTaskDesc()" aria-hidden="true">x</button><h4>'+taskName+' ('+taskKey+')</h4>'+
					'</div><div class="modal-body">'+
					'<table class="table table-bordered table-condensed"><thead><tr><th class="span2">Key</th><th>Value</th></tr></thead><tbody><tr><td colspan="2"><span class="label label-info">INPUT</span></td></tr>';
					var outputKey = '';
					var outputKeyVal = '';
					var outputKeyV1 = '';
					var outputKeyValV1 = '';
					for(var index in taskFormProperties){
						var formProperty = taskFormProperties[index];
						if(formProperty.id != 'outputKey') {
							if(formProperty.id == 'output') {
								outputKeyV1 = formProperty.id;
								outputKeyValV1 = formProperty.expression;
							}
							if(formProperty.expression != undefined) {
								// showPanel+='<tr><td>'+formProperty.id+'</td><td>'+syntaxJson(formProperty.expression)+'</td></tr>';
								if (isJsonV2(formProperty.expression)) {
									showPanel+='<tr><td class="span2"><span>'+formProperty.id+'</span></td><td>'+(JSON.stringify(formProperty.expression))+'</td></tr>';
								} else {
									showPanel+='<tr><td class="span2"><span>'+formProperty.id+'</span></td><td>'+formProperty.expression+'</td></tr>';
								}
							}
						} else {
							outputKey = formProperty.id;
							outputKeyVal = formProperty.expression;
						}
					}
					showPanel+='<tr><td colspan="2"><span class="label label-info">OUTPUT</span></td></tr>';
					if(outputKey != '') {
						showPanel+='<tr><td>'+outputKey+'</td><td>'+outputKeyVal+'</td></tr>';
					} else {
						showPanel+='<tr><td>'+outputKeyV1+'</td><td>'+outputKeyValV1+'</td></tr>';
					}
					showPanel+='</tbody></table></div></div>';
				}
				
				var mousePos = new MousePosition().mousePosition(e);
		        var  xOffset = 10;  
		        var  yOffset = 10;
		        var x = mousePos.x;
		        var y = mousePos.y;
		        
		        /* if(mousePos.x+630 > $(window).width() && x > 630) {
		        	x = x - 630;
		        } */
		        /* if(mousePos.y+520 > $(window).height() && y - $(window).scrollTop() > 520) {
		        	y = y - 520;
		        } */
		        // $("#tooltip").css("display","block").css("position","absolute").css("top",(y - yOffset) + "px").css("left",(x + xOffset) + "px"); 
		        $("#tooltip").append(showPanel);
		        if(mousePos.x - $(window).scrollLeft() + $("#tooltip").width() > $(window).width() && x > $("#tooltip").width()) {
		        	x = x - $("#tooltip").width();
		        	xOffset = -10;
		        }
		        if(mousePos.y - $(window).scrollTop() + $("#tooltip").height() > $(window).height() && y - $(window).scrollTop() > $("#tooltip").height()) {
	        		y = y - $("#tooltip").height();
	        		yOffset = -10;
	        	}
		        $("#tooltip").css("display","block").css("position","absolute").css("top",(y + yOffset) + "px").css("left",(x + xOffset) + "px"); 
			}else{
				$("#tooltip").css("display","none");
			}
		});
		
	}
	function closeTaskDesc(){
        $("#tooltip").css("display","none");
	}

	function validateFile(fileObject) {
		if (fileObject.files[0].type == "application/json") {
			$("#fileType").val("json");
			$("#import-file-btn").removeAttr("disabled");
		/* } else if (fileObject.files[0].type == "text/xml") {
			$("#fileType").val("bpmn");
			$("#import-file-btn").removeAttr("disabled"); */
		} else {
			$("#fileType").val("notsupport");
			$("#import-file-btn").attr("disabled", "disabled");
			alert("Only \"application/json\" file is supported.")
		}
	}
	
	function validateModelFileForm() {
		var file = $("#model-file").val();
		if (file.length == 0) {
			alert("Please select a json file to import");
			return false;
		}
		return true;
	}

	function importModel() {
		var projectId = $("#importModelForm").find(".project-selector-model-import").val();
		$("#importModelForm").attr("action", "/reparo/workflow/project/"+projectId+"/model/import");
		$("#importModelForm").submit();
	}
	
	function projectSelectorWorkflowdefChange() {
		var prj = $(".project-selector-workflowdef").val();
		$(".project-selector-model").val(prj);
		$(".project-selector-model-create").val(prj);
		$(".project-selector-model-import").val(prj);
		adjustDetailsShow(prj);
	}

	function projectSelectorModelChange() {
		var prj = $(".project-selector-model").val();
		$(".project-selector-workflowdef").val(prj);
		$(".project-selector-model-create").val(prj);
		$(".project-selector-model-import").val(prj);
		adjustDetailsShow(prj);
	}

	function adjustDetailsShow(prj) {
		if(prj == "ShowAllWorkflows") {
			$(".project-setting-1 .project-metadata-update").attr("href", "#");
			$(".project-metadata-project-id").text("");
			$(".project-metadata-src-label").text("");
			populateProjectMetadata(null, null);

			$(".process-definition-name-li").each(function() {
				$(this).show();
			});
			$(".process-definition-name-li:first").click();
			$(".process-model-name-li").each(function() {
				$(this).show();
			});
			$(".process-model-name-li:first").click();

			$(".project-roles-workflowdef-label").each(function() {
				$(this).hide();
			});
			$(".project-roles-model-label").each(function() {
				$(this).hide();
			});
		} else {
			loadProjectMetadata(prj, null);

			$(".process-definition-name-li").each(function() {
				$(this).hide();
			});
			$(".process-model-name-li").each(function() {
				$(this).hide();
			});
			$(".project-roles-workflowdef-label").each(function() {
				$(this).hide();
			});
			
			if($(".project-roles-workflowdef-label."+prj).length > 0) {
				$(".project-roles-workflowdef-label."+prj).each(function() {
					$(this).show();
				});
			}
			
			$(".project-roles-model-label").each(function() {
				$(this).hide();
			});
			
			if($(".project-roles-model-label."+prj).length > 0) {
				$(".project-roles-model-label."+prj).each(function() {
					$(this).show();
				});
			}

			if($(".process-definition-name-li."+prj).length > 0) {
				$(".process-definition-name-li."+prj).each(function() {
					$(this).show();
				});
				$(".process-definition-name-li."+prj+":first").click();
			} else {
				clearWorkflowDefinitionSelection();
			}

			if($(".process-model-name-li."+prj).length > 0) {
				$(".process-model-name-li."+prj).each(function() {
					$(this).show();
				});
				$(".process-model-name-li."+prj+":first").click();
			} else {
				clearWorkflowModelSelection();
			}
		}
	}

	function loadProjectMetadata(prj, inputMetadatas) {
		$(".project-setting-1 .project-metadata-update").attr("href", "#showProjectMetadataModal");

		$(".project-metadata-project-id").text(prj);
		try {
			$(".project-metadata-project-name").text($(".project-selector-workflowdef option[value="+ prj + "]").text());
		} catch (err) {
		}

		viewProjectMetadata();

		// clear model
		$(".project-metadata-src-label").text("");
		$(".project-metadata-edit-init-label").text("0");

		$(".project-metadata-edit-table").find("tbody").html("");
		
		$(".project-metadata-edit-alert-error").each(function() {
			$(this).addClass("hidden");
			$(this).hide();
		});

		$(".project-metadata-table").find("tbody").html("");

		$(".project-metadata-table")
		.find("tbody")
		.append(
				"<tr><td style=\"border:0px;\">Loading...</td><tr>");
		
		if(inputMetadatas == null) {
			try{
				var url = "/reparo/workflow/project/"+prj+"/metadata";
				$.get(url,function(data){
					metadatas = data.result.result;
					populateProjectMetadata(metadatas,prj);
				});
			}catch (e) {
			  console.log(e);
			}
		} else {
			populateProjectMetadata(inputMetadatas,prj);
		}
		
	}
	
	function populateProjectMetadata(metadatas, projectId) {
		$(".project-metadata-table").find("tbody").html("");
		if (metadatas != null && metadatas.length != 0) {
			try {
				$(".project-metadata-src-label").text(JSON.stringify(metadatas, undefined, 2));
			} catch(e) {
			}

			$(".project-metadata-table")
			.find("tbody")
			.append(
					"<tr><td style=\"border:0px;\" class=\"span2\">Name</td><td style=\"border:0px;\"  class=\"span3\">Description</td><td style=\"border:0px;\"  class=\"span1\">Type</td><td style=\"border:0px;\" class=\"span6\">Value</td></tr>");
			$.each(metadatas, function(index, metadata) {
				var value = metadata.value;
				try {
					value = syntaxJson(value);
				} catch(e) {
				}

				var info = "<tr><td>" + metadata.key + "</td><td>"
						+ metadata.desp + "</td><td>"
						+ metadata.type + "</td><td style='word-wrap:break-word; word-break:break-all;'><div style='margin:0px;padding:0px;max-height:300px;overflow:hidden;cursor:pointer;' onclick='showMore(this)'>" + value + "</div></td></tr>";
				$(".project-metadata-table").find("tbody").append(info);
			});
		} else {
			$(".project-metadata-table")
			.find("tbody")
			.append(
					"<tr><td style=\"border:0px;\">No project metadata found</td><tr>");
		}
	}

	function startEditProjectMetadata() {
		var prjId = $(".project-metadata-project-id").text();
		// Hide items
		$(".project-metadata-view-div").hide();
		
		$(".project-metadata-edit-btn").each(function() {
			$(this).addClass("hidden");
			$(this).hide();
		});
		
		$(".project-metadata-ok-btn").each(function() {
			$(this).addClass("hidden");
			$(this).hide();
		});

		// Show items
		$(".project-metadata-edit-div").each(function() {
			$(this).removeClass("hidden");
			$(this).show();
		});

		$(".project-metadata-view-btn").each(function() {
			$(this).removeClass("hidden");
			$(this).show();
		});

		$(".project-metadata-reset-btn").each(function() {
			$(this).removeClass("hidden");
			$(this).show();
		});
		
		$(".project-metadata-update-btn").each(function() {
			$(this).removeClass("hidden");
			$(this).show();
		});

		if($(".project-metadata-edit-init-label").text() == "1") {
			return;
		} else {
			poputlateEditView();
		}
	}

	function poputlateEditView() {
		resetProjectMetadataEditMessage();

		var metadatas=$(".project-metadata-src-label").text();
		metadatas = JSON.parse(metadatas);

		$(".project-metadata-edit-table").find("tbody").html("");
		$(".project-metadata-edit-table")
		.find("tbody")
		.append(
				"<tr><td style=\"border:0px;\" class=\"span2\">Name</td><td style=\"border:0px;\"  class=\"span3\">Description</td><td style=\"border:0px;\"  class=\"span1\">Type</td><td style=\"border:0px;\" class=\"span6\">Value</td><td style=\"border:0px;\" class=\"span1\"></td></tr>");
		$.each(metadatas, function(index, metadata) {
			var value = metadata.value;
			try {
				value = syntaxJsonString(value);
			} catch(e) {
			}

			appendEmptyItem();

			$(".project-metadata-edit-item:last").find(".project-metadata-key").val(metadata.key);
			$(".project-metadata-edit-item:last").find(".project-metadata-description").val(metadata.desp);
			$(".project-metadata-edit-item:last").find(".project-metadata-value").val(value);
			$(".project-metadata-edit-item:last").find(".project-metadata-value-type-selector").val(metadata.type);
		});
		$(".project-metadata-edit-init-label").text("1");
	}
	
	function appendEmptyItem() {
		var typeSelector = "<select class='span1 project-metadata-value-type-selector' id='project-metadata-value-type-selector' name='project-metadata-value-type-selector'>"
			+"<option value='string'>String</option>"
			+"<option value='number'>Number</option>"
			+"<option value='integer'>Integer</option>"
			+"<option value='boolean'>Boolean</option>"
			+"<option value='array'>Array</option>"
			+"<option value='object'>Object</option>"
			+"</select>";

		var info = "<tr class=\"project-metadata-edit-item\"><td><input type=\"text\" class=\"span2 project-metadata-key\" placeholder=\"Key\"></td><td>"
			+ "<input type=\"text\" class=\"span3 project-metadata-description\" placeholder=\"Description\">" + "</td><td><div style='margin:0px;padding:0px;max-height:300px;'>"
			+ typeSelector + "</td><td>"
			+ "<textarea class=\"span5 project-metadata-value\" rows=\"2\" placeholder=\"Value\"></textarea>" + "</div></td><td class=\"span1\">"
			+ "<i class=\"icon-remove\" style=\"margin-top:2px;margin-left:1px;margin-right:1px\" onclick=\"removeProjectMetadataItem(this)\"></i>"
			+ "<i class=\"icon-plus\" style=\"margin-left:1px;margin-right:1px\" onclick=\"addProjectMetadataItem(this)\"></i>"
			+"</td></tr>";
		$(".project-metadata-edit-table").find("tbody").append(info);
	}

	function resetEditView() {
		var confirmResult = confirm("Are you sure to reset all items to the last saved version?");
		if(confirmResult) {
			poputlateEditView();
		}
	}

	function viewProjectMetadata() {
		var prjId = $(".project-metadata-project-id").text();
		// Hide items
		$(".project-metadata-edit-div").each(function() {
			$(this).addClass("hidden");
			$(this).hide();
		});
		
		$(".project-metadata-view-btn").each(function() {
			$(this).addClass("hidden");
			$(this).hide();
		});
		
		$(".project-metadata-reset-btn").each(function() {
			$(this).addClass("hidden");
			$(this).hide();
		});
		
		$(".project-metadata-update-btn").each(function() {
			$(this).addClass("hidden");
			$(this).hide();
		});
		
		// Show items
		$(".project-metadata-view-div").show();

		$(".project-metadata-edit-btn").each(function() {
			$(this).removeClass("hidden");
			$(this).show();
		});
		
		$(".project-metadata-ok-btn").each(function() {
			$(this).removeClass("hidden");
			$(this).show();
		});
	}

	function newProjectMetadataItem() {
		// var item = $(".project-metadata-edit-item:last");
		// console.log(item.length);
		// console.log(item);
		appendEmptyItem();
	}

	function addProjectMetadataItem(obj) {
		var item = $(obj).parents(".project-metadata-edit-item");
		var clone = item.clone();
		clone.find(":text").val('');
		clone.find(":input").val('');
		clone.insertAfter(item);
	}

	function removeProjectMetadataItem(obj) {
		var item = $(obj).parents(".project-metadata-edit-item");
		var confirmResult = confirm("Are you sure to remove this item?");
		if(confirmResult) {
			item.remove();
		}
	}

	function updateProjectMetadata() {
		if(!checkMetadataToUpdate()) {
			return;
		} else {
			resetProjectMetadataEditMessage();
		}

		var confirmResult = confirm("Are you sure to update the project metadata using given items?");
		if(!confirmResult) {
			return;
		}

		var metadatas = getMetadataToUpdate(); 
		var metadatasString=JSON.stringify(metadatas);
		// console.log(metadatasString);

		var prjId = $(".project-metadata-project-id").text();

		$.ajax({
		    type:"POST",
		    url:'/reparo/workflow/project/' + prjId + '/metadata/reset',
		    data: metadatasString,
		    contentType: "application/json",
		    beforeSend:function(){
		    },
		    success:function(data){
		    	loadProjectMetadata(prjId, metadatas);
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    	setProjectMetadataEditMessage(textStatus == 'success', textStatus);
		    },
		    error: function(){
		    }
		 });
	}

	function setProjectMetadataEditMessage(result, message) {
		$(".project-metadata-edit-alert-error").each(function() {
    		if(result) {
    			$(this).removeClass("alert-error");
    			$(this).addClass("alert-success");
    			$(".project-metadata-edit-alert-error-message").text(message);
	    	} else {
	    		$(this).removeClass("alert-success");
	    		$(this).addClass("alert-error");
    			$(".project-metadata-edit-alert-error-message").text(message);
	    	}
			$(this).removeClass("hidden");
			$(this).show();
		});
	}

	function resetProjectMetadataEditMessage() {
		$(".project-metadata-edit-alert-error").each(function() {
			$(this).removeClass("alert-error");
			$(this).removeClass("alert-success");
			$(".project-metadata-edit-alert-error-message").text("");

			$(this).addClass("hidden");
			$(this).hide();
		});
	}

	function checkMetadataToUpdate() {
		var errMessage = '';
		var prjId = $(".project-metadata-project-id").text();
		prjId = $.trim(prjId);
		if(prjId == null || prjId.length == 0) {
			setProjectMetadataEditMessage(false, "Empty project id is not allowed.");
			return false;
		}

		if($(".project-metadata-edit-table").find("tbody").find(".project-metadata-edit-item").length == 0) {
			console.log("No content found.");
			var confirmResult = confirm("Are you sure to remove all metedatas of project " + prjId + "?");
			if(!confirmResult) {
				return false;
			}
		}

		var result = true;
		$(".project-metadata-edit-table").find("tbody").find(".project-metadata-edit-item").each(function() {
			var key = $(this).find(".project-metadata-key").val();
			if($.trim(key) == "") {
				setProjectMetadataEditMessage(false, "Empty key is not allowed.");
				result = false;
				return;
			}
			if(!/^[a-zA-Z][0-9a-zA-Z]*$/.test($.trim(key))) {
				setProjectMetadataEditMessage(false, "Invalid character is found in key: " + $.trim(key) + ". Note: keys cannot start with number, contain blank or special character");
				result = false;
				return;
			}
			var value = $(this).find(".project-metadata-value").val();
			if($.trim(value) == "") {
				setProjectMetadataEditMessage(false, "Empty value of key \""+ key +"\" is not allowed.");
				result = false;
				return;
			}
		});
		
		// console.log(result);
		return result;
	}

	function getMetadataToUpdate() {
		var prjId = $(".project-metadata-project-id").text();
		var metadatas = new Array();
		$(".project-metadata-edit-table").find("tbody").find(".project-metadata-edit-item").each(function() {
			var metadata = {};
			metadata['projectId'] = prjId;
			
			var key = $(this).find(".project-metadata-key").val();
			metadata['key'] = $.trim(key);
			metadata['desp'] = $(this).find(".project-metadata-description").val();
			metadata['type'] = $(this).find(".project-metadata-value-type-selector").val();

			var value = $(this).find(".project-metadata-value").val();
			metadata['value'] = $.trim(value);
			metadatas.push(metadata);
		});
		return metadatas;
	}

	function strToJson(str){
		return (new Function("return " + str))();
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
	
	function isJsonV2(data) {
    	try {
    		if (typeof data == 'object') {
    			return true;
    		}
			var unescapeData= htmlEncodeByRegExp(data);
			var json = JSON.parse(unescapeData);
			if (typeof json == 'object') {
				return true;
			}
		} catch (e) {
			return false;
		}
    }
</script>