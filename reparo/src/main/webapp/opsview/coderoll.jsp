<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="java.util.List" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="coderoll" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062664,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    <b>No application rolling code currently.</b>
<% } else { %>
	<table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
        <td style="text-align:center"><b>Code Rolls</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    </tr></tbody></table>
    
	<table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
		<thead><tr><th>Function/Services</th><th>FQDN</th>
            <th>Description</th><th>Timestamp</th></tr></thead>
		<% 
    		for (Entity entity : result.getResult()) {  %>
    		<th colspan="12" style="background-color:#EFEFEF">	
    			<%= entity.getName()%>
    		</th>
    		<% List<Entity> appChild = entity.getChildren("appChild"); 
    			for (Entity child : appChild) {
    		%>
	    		    <tr valign=top>
	    		    <td nowrap><%=child.get("entry")%></td>
	    		    <td nowrap>
                        <% if (!StringUtils.isBlank(child.get(StateConstants.FQDN))) { %>
                            <a href="/reparo/go/<%=ServletUtils.urlEncode(child.get(StateConstants.FQDN))%>"><%=child.get(StateConstants.FQDN)%></a>
                        <% } %>
                    </td>
	        	    <td><%=StringUtils.defaultString(child.get(StateConstants.DESCRIPTION))%></td>
	        	    <td><%=StringUtils.defaultString(child.get(StateConstants.CREATED))%></td>
	        	    </tr>
	        	<% } %>
        <% } %>
	</table>
<% } %>
</div>
<script type="text/javascript">

</script>
<%@include file="../apifooter.jsp"%>
