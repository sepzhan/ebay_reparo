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

<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
int statusCode = it.getStatus().getStatusCode();
String consoleLog = "";
if(statusCode == PaasStatus.OK){
	consoleLog = it.getStatus().getMessage();
}else{
	consoleLog = "console log not found";
}
%>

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

</style>

<jsp:include page="navbar.jsp">
	<jsp:param name="header" value="consolelog" />
</jsp:include>
<div class="resultdata">
      <%=consoleLog%>
</div>
		
<%@include file="../apifooter.jsp"%>


