<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.List" %>
<%@page import="java.net.URLEncoder" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="capaddlimits" />
</jsp:include>
<script>
	$(function() {
		$("#accordion").accordion({autoHeight: false, active:false, collapsible:true, heightStyle: "content", navigation:true});
	});
</script>
<style>
	.accordionfont{
		font-size:0.9em;
		font-family:Arial
	}
</style>

<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> Capacity Threshold
        </div>
        <div class="box-table">
        	<div class="content-inner">
         		<form>
				<%
				EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
				String successMsg = it.getStatus().getMessage();
				EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
				if (result == null) {
				%>
				No Availability Zone information available
				<%
				} else {
				%>
				<div id="accordion">
					<%for(Entity az : result.getResult()) { %>
						<font size="1" face="Arial">
						<%=StringUtils.defaultString(az.getName()).toUpperCase() %>
						<span style="float:right;">
	                		<li class="menu">
					        <a class="btn" data-toggle="dropdown" href="#n-<%=az.getName()%>" style="position:relative;height:15px;width:30px;">
					        <i class="icon-cog"></i> <b class="caret"></b></a>
					        <ul class="dropdown-menu pull-right act">
					        	<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
					        		<li><a href="#" onClick="MyWindow=window.open('/reparo/phantom/status/<%=az.getName()%>?page=/dashboard/phantom/Capadd.jsp','MyWindow'); return false;">Add Capacity</a></li>
					            <% } %>
					            <% if (PaasContext.getProperty("foreman_endpoint") != null) { %>
					                <li><a target=_blank href="<%=az.get("foreman_endpoint")%>">Foreman</a></li>
					                <li><a href="#" onClick="MyWindow=window.open('<%=PaasContext.getProperty("foreman_endpoint")%>','MyWindow'); return false;">Foreman</a></li>
					            <%  } %>
					            <% if (PaasContext.getProperty("grafana.uri") != null) { %>
					            	<li><a href="#" onClick="MyWindow=window.open('<%=PaasContext.getProperty("grafana.uri")%>','MyWindow'); return false;">Grafana</a></li>
					            <%  } %>	
					            <%  if (PaasContext.getProperty("zabbix." + az.getName() + ".uri") != null) { %>
					                <li><a href="#" onClick="MyWindow=window.open('<%=PaasContext.getProperty("zabbix." + az.getName() + ".uri")%>','MyWindow'); return false;">Zabbix</a></li>
					            <%  } %>
					            
					            	<li><a href="#" onClick="window.location.href='/reparo/capadd/capaddreport?az=<%=az.getName() %>'; return false;">View cap-add report</a></li>
					        </ul></li>
					    </span>
						</font>
						<div>
							<ul class="nav nav-tabs">
								<li class="nav active accordionfont"><a href="#<%=az.getName() %>_mptprod" data-toggle="tab">MPT-PROD</a></li>
								<li class="nav accordionfont"><a href="#<%=az.getName() %>_dev" data-toggle="tab">DEV</a></li>
							</ul>
							<div class="tab-content toolbar">
								<div id="<%=az.getName() %>_mptprod" class="tab-pane fade in active">
									<table class="table table-condensed table-striped table-layout:fixed">
									<tr width="40%" class="info">
									<td class="accordionfont">Flavor</td>
									<td  width="25%" class="accordionfont">Min</td>
									<td  width="25%" class="accordionfont">Max</td>
									<td width="10%" class="accordionfont">Actions</td></tr>
									<%if(az.getChildren("flavor") != null) {
										List<Entity> flavorEntities = az.getChildren("flavor");
										for(Entity flavor : flavorEntities) {
											String vpc = flavor.get("vpc");
											if (vpc.equalsIgnoreCase("mptprod")) {
										%>
											<tr>
												<td class="accordionfont"><span id="flavor_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>"><%=StringUtils.defaultString(flavor.get("flavor"))%></span>
		                                		<td class="accordionfont" id="lower_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>"><%=StringUtils.defaultString(flavor.get("lowerlimit"))%></td>
												<td width="class="accordionfont" id="upper_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>"><%=StringUtils.defaultString(flavor.get("upperlimit"))%>
									 			<td><a title="updatelimits" id="<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>"><i class="icon-edit"></i><small>Edit</small></a> &nbsp;</td>
									 			<input type="hidden" id="az_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>" value=<%=az.getName() %>> 
									 			<input type="hidden" id="vpc_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>" value=<%=StringUtils.defaultString(flavor.get("vpc"))%>> 
											</tr>
										<%}%>
									<%	}
									}%>
									</table>
								</div>
								<div id="<%=az.getName() %>_dev" class="tab-pane fade">
									<table class="table table-condensed table-striped table-layout:fixed">
									<tr width="40%" class="info">
									<td class="accordionfont">Flavor</td>
									<td width="25%" class="accordionfont">Min</td>
									<td width="25%" class="accordionfont">Max</td>
									<td width="10%" class="accordionfont">Actions</td></tr>
									<%if(az.getChildren("flavor") != null) {
										List<Entity> flavorEntities = az.getChildren("flavor");
										for(Entity flavor : flavorEntities) {
											String vpc = flavor.get("vpc");
											if (vpc.equalsIgnoreCase("dev")) {
										%>
											<tr>
												<td class="accordionfont"><span id="flavor_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>"><%=StringUtils.defaultString(flavor.get("flavor"))%></span>
		                                		<td class="accordionfont" id="lower_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>"><%=StringUtils.defaultString(flavor.get("lowerlimit"))%></td>
												<td width="class="accordionfont" id="upper_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>"><%=StringUtils.defaultString(flavor.get("upperlimit"))%>
									 			<td><a title="updatelimits" id="<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>"><i class="icon-edit"></i><small>Edit</small></a> &nbsp;</td>
									 			<input type="hidden" id="az_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>" value=<%=az.getName() %>> 
									 			<input type="hidden" id="vpc_<%=az.getName() %>_<%=StringUtils.defaultString(flavor.getName())%>" value=<%=StringUtils.defaultString(flavor.get("vpc"))%>> 
											</tr>
										<%}%>
									<%	}
									}%>
									</table>
								</div>
							</div>
						</div>
					<% } %>
				</div>
				<%
				}
				%>
				</form>
        	</div>
        </div>
    </div>
</div>
<input type="hidden" id="globalmessage" value="<%=successMsg%>"%>

<form method="post" action="/reparo/capadd/updatecapaddlimits" onSubmit="$('body').addClass('loading');">
<div class="modal fade" id="myModal" tabindex="-1" role="dialog" aria-labelledby="myModalLabel">
  <div class="modal-dialog" role="document">
    <div class="modal-content">
      <div class="modal-header">
        <button type="button" class="close" data-dismiss="modal" aria-label="Close"><span aria-hidden="true">&times;</span></button>
        <h4 class="modal-title" id="myModalLabel">Update Add Capacity Threshold limits</h4>
      </div>
      <div class="modal-body">
      <table class="table table-condensed table-striped table-layout:fixed">
       		<tr class="info">
       			<td>Flavor</td>
       			<td></td>
       			<td id="modalflavor"></td>
       		</tr>
       		<tr>
       			<td class="accordionfont">VPC</td>
       			<td></td>
       			<td id="modalvpc"></td>
       		</tr>
       		<tr>
       			<td class="accordionfont">Minimum</td>
       			<td></td>
       			<td><input type="text" id="modalminlimit" name="modalminlimit"/></td>
       		</tr>
       		<tr>
       			<td class="accordionfont">Maximum</td>
       			<td></td>
       			<td><input type="text" id="modalmaxlimit" name="modalmaxlimit"/>
       			</td>
       		</tr>
      </table>
      <input type="hidden" id="hiddenaz" name="hiddenaz">
      <input type="hidden" id="hiddenflavor" name="hiddenflavor">
      <input type="hidden" id="hiddenvpc" name="hiddenvpc"> 
      </div>
      <div class="modal-footer">
        <button type="button" class="btn btn-default" data-dismiss="modal">Close</button>
        <button type="submit" class="btn btn-primary">Save changes</button>
      </div>
    </div>
  </div>
</div>
</form>

<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
$( window).on("load",function() { 
	var msg = $('#globalmessage').val();
	if(msg.indexOf("Success") != -1) {
		handleSuccess(msg);
	}
});

$(".toolbar a").live("click", function () {
    var vpcflavor = $(this).attr('id');
    var vpc = 'vpc_'+vpcflavor;
    var flavor = 'flavor_'+vpcflavor;
    var lowerlimit = 'lower_'+vpcflavor;
    var upperlimit = 'upper_'+vpcflavor;
    var az = 'az_'+vpcflavor;
    
    $('#modalvpc').html($("#"+vpc).val());
    $('#modalflavor').html($("#"+flavor).html());
    $('#modalminlimit').val($("#"+lowerlimit).html());
    $('#modalmaxlimit').val($("#"+upperlimit).html());
    $("#hiddenaz").val($("#"+az).val());
    $("#hiddenflavor").val($("#"+flavor).html());
    $("#hiddenvpc").val($("#"+vpc).val());
    
    $('#myModal').modal('show');
});

$('.dropdown-menu a').click(function(e) {
   return false;
});

$('.menu a').click(function(e) {
	$("#accordion").accordion({autoHeight: false, active:false, collapsible:false, heightStyle: "content", navigation:true});
});
</script>
