<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.ipmi.BMC" %>
<%@page import="com.ebay.cloud.reparo.iaas.IaasManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062650, 
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
String successMsg = it.getStatus().getMessage();
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null) {
%>
    <b>Asset not found.</b>
<% 
} else {
    Entity asset = result.getSingle();
    pageContext.setAttribute("asset", asset);
    String subnets = result.getMetadata().get("subnets");
    if(subnets != null) {
    	subnets = subnets.replaceAll(",", "<br/>");
    } else {
    	subnets = "";
    }
    String vlans = result.getMetadata().get("vlans");
    if(vlans != null) {
    	vlans = vlans.replaceAll(",", "<br/>");
    } else {
    	vlans = "";
    }
    
    
%>
    <%@include file="helpers/assetheader.jsp"%>
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-briefcase"></i> Asset
        </div>
        <form id="ironic-form" method="POST" >
          <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <%
                String az = result.getMetadata().get("az");
                String ironicRegions = result.getMetadata().get("ironicRegions");
                String[] regions = ironicRegions.split(",");
                String rrLabel = result.getMetadata().get("rrLabel");
                boolean flipVlan = false;
                if("hadoop".equalsIgnoreCase(rrLabel)) {
                	flipVlan = true;
                }
                boolean eazNetwork = false;
                if("true".equalsIgnoreCase(result.getMetadata().get("eaz"))) {
                	eazNetwork = true;
                }
            %>
            <tr><td><b>Asset ID</b></td><td><%=asset.getName()%></td></tr>
            <tr><td><b>Bubble ID</b></td><td><%=result.getMetadata().get("bubble") %></td></tr>
            <tr><td><b>Subnets</b></td><td><%=subnets%></td></tr>
            <tr><td><b>VLANs</b></td><td><%=vlans%></td></tr>
            <tr><td><b>Native VLAN</b></td><td><%=result.getMetadata().get("nativeVlan")%></td></tr>
            <tr><td width="38%"><b>C3 AZ</b></td><td>
              <select name="az" id="az" <%if (az != null && az.length() > 0) { %> disabled <% } %>>
                <option value=""></option>
              <% for(String region : regions) { %>
                <option value="<%= region %>" <% if(region.equalsIgnoreCase(az)) { %> selected <% } %> ><%= region %></option>
              <% } %>
              </select> *
              <%if (az != null && az.length() > 0) { %>
              <input id="az" type="hidden" name="az" value="<%= az %>">
              <% } %>
            </td></tr>
            <tr><td><b>Routed (Flat) Network</b></td><td><input id="registerasvrf" type="checkbox" name="registerasvrf" value="true" <% if(StringUtils.containsIgnoreCase(PaasContext.getProperty("flatnetwork.enable.azs"), az) && !eazNetwork) { %> checked="checked"<% }%>/></td></tr>
            <tr><td><b>VRF (Flip Vlan)</b></td><td><input id="flipvlan" type="checkbox" name="flipvlan" value="true" <% if (flipVlan && !eazNetwork) { %>checked="checked"<% } %>/></td></tr>
            <tr><td><b>Owner Type</b></td><td>
              <input id="owner_type_project" type="radio" name="owner_type" value="project"
                data-toggle="tooltip" data-placement="right" title="Reserve for a particular C3 tenant">&nbsp;Project (Tenant)&nbsp;&nbsp;&nbsp;&nbsp;
              <input id="owner_type_team" type="radio" name="owner_type" value="team"
                data-toggle="tooltip" data-placement="right" data-original-title="Reserve for a group of C3 tenants belong to a bigger orgnization">&nbsp;Team Tag
            </td></tr>
            <tr><td><b>Owner Name</b></td><td>
              <input id=owner_name type="text" class="input-large" name="owner_name" value=""
                data-toggle="tooltip" data-placement="right" data-original-title="Tenant or team tenant name in C3">
            </td></tr>
            <tr><td><b>Number of IPs Per Subnet</b></td><td>
              <input id="num_of_ips" type="text" class="input-large" name="num_of_ips" value="" 
                data-toggle="tooltip" data-placement="right" title="Optional, default to total number of assets linked to the switch">
            </td></tr>
            <tr><td><b>Include RR Label</b></td><td>
              <input id="include_rr" type="checkbox" name="include_rr" checked="checked" value="true"
                data-toggle="tooltip" data-placement="right" title="Reserve rack/assets by RR label"></td></tr>
            <tr><td><b>Target VPC</b></td><td>
              <select name="targetvpc" id="targetvpc" data-toggle="tooltip" data-placement="right" title="Reserve rack/assets for a particular C3 VPC">
                <option value=""></option>
                <option value="mpt-prod">mpt-prod</option>
                <option value="eaz">eaz</option>
                <option value="rnpci">rnpci</option>
                <option value="pci">pci</option>
                <option value="dev">dev</option>
                <option value="tcp">tcp</option>
              </select>
            </td></tr>
            <tr><td><b>Override SPC</b></td><td>
              <input id="spc" type="text" class="input-large" name="spc" value=""
                data-toggle="tooltip" data-placement="right" title="Optional, default to the SPC information in CMS">
            </td></tr>
            </table>
          </div>
          <div class="box-footer">
            <a href="#" class="btn" onClick="reset()">Reset</a>
            <a href="#" class="btn btn-primary" onClick="register2Ironic()">Register to Ironic</a></div>
          <input id="bubbleid" type="hidden" name="bubbleid" value="<%=result.getMetadata().get("bubble")%>">
          <input id="subnets" type="hidden" name="subnets" value="<%=result.getMetadata().get("subnets")%>">
          <!-- input id="az" type="hidden" name="az" value="<%=result.getMetadata().get("az")%>"-->
        </form>
    </div>    
<% } %>
</div>
<%@include file="../apifooter.jsp"%>

<script type="text/javascript">
$( window).on("load",function() { 
	var msg = $('#globalmessage').val();
	if(msg.indexOf("updated:") != -1) {
	handleSuccess(msg);
	}
});

$(document).ready(function(){
    $('[data-toggle="tooltip"]').tooltip(); 
}); 

function reset() {
    $("#registerasvrf")[0].checked = false;
    $("#owner_type_project")[0].checked = false;
    $("#owner_type_team")[0].checked = false;
    $("#owner_name")[0].value = "";
    $("#targetvpc")[0].selectedIndex = "-1";
}

$(function() {
    $(document).tooltip({
        track:true
    });
});

function register2Ironic() {
	if($("#owner_type_project")[0].checked || $("#owner_type_team")[0].checked) {
		if($("#owner_name")[0].value == "") {
			alert("Owner name not specified!")
			return false;
		}
	}
	if($("#owner_name")[0].value != "") {
		if($("#owner_type_project")[0].checked == false
				&& $("#owner_type_team")[0].checked == false) {
			alert("Owner type not specified!")
            return false;
		}
	}
    handleSuccess("Initiating ironic registration, please wait one moment...");
    $('body').addClass('loading');
    var url = "/reparo/assets/register2ironic/<%=ServletUtils.urlEncode(result.getMetadata().get("rackid"))%>/<%=ServletUtils.urlEncode(result.getSingle().getName())%>";
    $("#ironic-form").attr("action", url);
    $("#ironic-form").attr("type", "POST");
    $("#ironic-form").submit();
}
</script>