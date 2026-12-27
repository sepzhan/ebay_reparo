<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil"%>
<%@page import="com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao"%>
<%@page import="java.util.Calendar" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="recomresult" />
</jsp:include>
<div class="resultdata">
	<div class="span11" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-wrench"></i> Recom Result
		</div>
		<%
        EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>

		<span style="float: right">
			<br>
			<a href="/dashboard/maf/index.jsp">MAF</a> &nbsp;/&nbsp;
			<a href="/reparo/maf/delosaudit">Delos Audit</a>
			<br>
		</span>
		 
		<% if (result != null) {
			int status = it.getStatus().getStatusCode(); 
			String msg = it.getStatus().getMessage(); %> <br>
			<h4><%=msg%></h4> 
			<br>
		<% } %>
		
	</div>
</div>
<%@include file="../../apifooter.jsp"%>