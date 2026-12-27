<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.util.LOG" %>
<%@page import="java.util.Arrays" %>
<%@page import="java.util.ArrayList" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="alertedservers" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No alerts in db.
<% } else {
	Entity metaEntity = result.getMetadata();
	boolean ismore = StringUtils.equalsIgnoreCase(metaEntity.get("ismore"), "true");
	int currentIndex = Integer.parseInt(metaEntity.get("currentIndex"));
	int newIndex = Integer.parseInt(metaEntity.get("newIndex"));
	String target = metaEntity.get("target");
	String totalcount = metaEntity.get("totalcount");
	String queued = metaEntity.get("QUEUED");
	String accepted = metaEntity.get("ACCEPTED");
	String Declined = metaEntity.get("DECLINED");
	String alertTypesStr = metaEntity.get("alertTypes");
	List<String> alertTypes = new ArrayList<String>();
	if(StringUtils.isNotBlank(alertTypesStr)){
		alertTypes =  Arrays.asList(alertTypesStr.split(","));
	}
	String currentType = request.getParameter("type");
	String state = request.getParameter("state");
	List<String> stateTypes = Arrays.asList("ACCEPTED","QUEUED","DECLINED");
	
	%>
	<div class="content-box map-box" style="height:380px !important">
				<div class="content-box-header">
                    Alerted Servers Report (Last 30 days)
				</div>
				<% if(PaasContext.getBooleanProperty("alertedhypervisors.graph.enable",true)) { %>
				<div class="row-fluid">
                   <%
                   try{
                	   Chart.chartAlerted(out, 300);
                   }catch(Exception e){
                	   
                   }
                   %>
			    </div>
			    <%} %>
	</div>
	<br/><br/><br/>
	<div><table class="table table-condensed table-nonfluid"><tbody><tr>
   	<font size="6"><b>Alerted C3 Servers</b> (Since March 22, 2017)</font>
    </tr></tbody></table>
	<br/>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total Alerts</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=totalcount%></h4></div></td>
    <td style="text-align:center"><b>Queued</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#dTable'), 'QUEUED', ['state']);"><h4><%=queued%></h4></div></td>
    <td style="text-align:center"><b>Accepted</b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), 'ACCEPTED', ['state']);"><h4><%=accepted%></h4></div></td>
    <td style="text-align:center"><b>Declined</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'DECLINED', ['state']);"><h4><%=Declined%></h4></div></td>
    
    <td style="text-align:center"><br/><div><input type="text" placeholder="host or uuid" id="search" style="height: 35px;"> &nbsp; 
    <select id="alert_type" style="height: 45px;">
     <% for(String type : alertTypes) {%>
       <option value="<%=type%>" <%if(StringUtils.equals(currentType, type)) {%>selected='selected'<%} %>> <%=type%></option>
     <%} %>
     <option value="all" <%if(StringUtils.equalsIgnoreCase(currentType, "all") || StringUtils.isBlank(currentType)) {%> selected='selected'<%} %>>all</option>
    </select> &nbsp;
    
    <select id="state_type" style="height: 45px;">
     <% for(String type : stateTypes) {%>
       <option value="<%=type%>" <%if(StringUtils.equals(state, type)) {%>selected='selected'<%} %>> <%=type%></option>
     <%} %>
     <option value="all" <%if(StringUtils.equalsIgnoreCase(state, "all") || StringUtils.isBlank(state)) {%> selected='selected'<%} %>>all</option>
    </select> &nbsp;
   
    
    <input type="submit" class="btn btn-small" value="Search" id="searchAlerts"></div></td>
    
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr>
    	<th nowrap>Target</th><th nowrap>Type</th><th nowrap>State</th><th nowrap>Source</th><th nowrap>Details</th>
        <th>Alerted Date</th><th>Updated Date</th>
    </tr></thead><tbody>
    <%
    for (Entity entity : result.getResult()) {
        pageContext.setAttribute("entity", entity);
    %>
        <tr valign=top>
        <td nowrap><%=entity.get("target")%></td>
        <td nowrap><%=entity.get("type")%></td>
        <th>
       	 <% if ("ACCEPTED".equalsIgnoreCase(entity.get("state"))) { %>
                <span class="label label-success">ACCEPTED</span>
            <% } else if ("QUEUED".equalsIgnoreCase(entity.get("state"))) { %>
                <span class="label label-warning">QUEUED</span>
            <% } else { %>
                <span class="label label-info"><%=entity.get("state")%></span>
            <% } %>
        </th>
        <td nowrap><%=entity.get("source")%></td>
        <td>
        <% if(entity.get("jobid") != null) {%>
        <font color="#6C6C6C" style="font-weight:bold;">Job:&nbsp;</font><a onClick="$('body').addClass('loading');" href="/reparo/jobs/details/<%=entity.get("jobid")%>"><%=entity.get("jobname")%></a>
        <br />
        <% } %>
        <% if(entity.get(StateConstants.ASSETID) != null) {%>
        <font color="#6C6C6C" style="font-weight:bold;">Asset:&nbsp;</font><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=entity.get(StateConstants.RACKID)%>/<%=entity.get(StateConstants.ASSETID)%>"><%=entity.get(StateConstants.ASSETID)%></a>
        <% } %>
        </td>
        <td nowrap><%=entity.get("alertDate")%></td>
        <td nowrap><%=entity.get("updatedDate")%></td>
        </tr>
    <% } %>
    </tbody></table>
    <div>
    <small>Showing <%=currentIndex %> to <%=newIndex%></small>
    <% if(StringUtils.equalsIgnoreCase(metaEntity.get("ismore"), "true")){
     %>
          &nbsp; &nbsp;
          <small><a href="/reparo/remediate/alertedservers?skip=<%=newIndex%>&target=<%=target%>">More...</a></small>
     <% }%>
    </div>
<% } %>
</div>
 <script type="text/javascript">
$("#dTable").tablesorter();
$("#searchAlerts").click(function(){
	var search = $("#search").val();
	var selectType = $("#alert_type").val().trim();
	var stateType = $("#state_type").val().trim();
	if(search != '' && search != null) {
		window.location.href = '/reparo/remediate/alertedservers?target='+search+'&type='+selectType+'&state='+stateType;
	}else{
		window.location.href = '/reparo/remediate/alertedservers?type='+selectType+'&state='+stateType;
	}
});
</script> 
<%@include file="../apifooter.jsp"%>
