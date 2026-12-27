<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.List" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
int size = 0;
if (result == null) {
%>
No Switches associated with the rack
<% } else {
	Entity rack = result.getSingle();
	List<Entity> switches = rack.getChildren("switches");;
	List<Entity> interfaces = rack.getChildren("interfaces");
%>
	<div class="box-header" style="background:#EFEFEF">
	    <i class="icon-th"></i> Switches - <%=rack.getName()%> 
	</div>
	<table id="sTable" class="table table-bordered table-striped table-condensed">
		<thead><tr><th>Asset</th><th>IP</th><th>Name</th><th>Bubble</th><th>BridgeGroup</th><th>VLan</th><th>Subnet</th><th>DHCP Scope</th>
		<tbody>	
<%
        if (switches != null) {
    	    for (Entity res : switches) {
    		    String cssClass = StringUtils.defaultString(res.get("subnet")) == "" ? "error" : "";
%>

		        <tr valign=top class=<%=cssClass%>>
			    <td><%=StringUtils.defaultString(res.get("asset"))%></td>
			    <td><%=StringUtils.defaultString(res.get("ip"))%></td>
			    <td><%=StringUtils.defaultString(res.get("name"))%></td>
			    <td><%=StringUtils.defaultString(res.get("bubble"))%></td>
			    <td><%=StringUtils.defaultString(res.get("bridgegroup"))%></td>
			    <td><%=StringUtils.defaultString(res.get("vlan"))%></td>
			    <td><%=StringUtils.defaultString(res.get("subnet"))%></td>
			    <td><%=StringUtils.defaultString(res.get("dhcpscope"))%></td>
		        </tr>
<%
            }
    	}
%>
		</tbody>
	</table>

	<div class="box-header" style="background:#EFEFEF">
	    <i class="icon-th"></i> Interfaces [<%=(interfaces != null ? interfaces.size() : "none")%>]
	</div>
	<table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
		<thead><tr><th>Asset</th><th>Interface</th><th>Port</th><th>Vlan</th><th>Subnet</th>
		<tbody>	
<%
        if (interfaces != null) {
            for (Entity res : interfaces) {
    		    String cssClass = StringUtils.defaultString(res.get("subnet")) == "" ? "error" : "";
%>
                <tr valign=top class=<%=cssClass%>>
			    <td nowrap><%=StringUtils.defaultString(res.get("asset"))%></td>
			    <td nowrap><%=StringUtils.defaultString(res.get("interface"))%></td>
			    <td nowrap><%=StringUtils.defaultString(res.get("port"))%></td>
			    <td nowrap><%=StringUtils.defaultString(res.get("vlan"))%></td>
			    <td nowrap><%=StringUtils.defaultString(res.get("subnet"))%></td>
                </tr>
<% 
            }
    	}
%>
		</tbody>
	</table>
<%
	}
%>
<div class="diagnosticModal"></div>
<%@include file="../apifooter.jsp"%>
<script type="text/javascript">
    $("#dTable").tablesorter({sortList: [[0,0]]});
</script>

