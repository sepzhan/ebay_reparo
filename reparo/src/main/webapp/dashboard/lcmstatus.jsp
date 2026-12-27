<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="./navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");

if (it == null || it.getResult()==null ||it.getResult().getTotalNum()==0) {
%>
    <b>entity not found.</b>
<% 
} else {
    //Entity entity = result.getSingle();
    String internal_status = it.getResult().getSingle().get("internal_status");
    String status = it.getResult().getSingle().get("status");
%>
    Reparo LCM Status is : <b><%=internal_status%></b><br>
    Mapping Status is : <b><%=status%></b>
<% } %>
</div>

<%@include file="../apifooter.jsp"%>
