<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.techrefresh.TechrefreshStatus" %>
<jsp:include page="../../header.jsp"/>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="techrefreshvms" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null)? null : it.getResult();
int limit=new Integer(result.getMetadata().get("page_limit"));
int skip=new Integer(result.getMetadata().get("page_skip"));
int days=new Integer(result.getMetadata().get("page_days"));
String type=result.getMetadata().get("page_type");
String pageFilter=("null".equals(result.getMetadata().get("page_filter")) || result.getMetadata().get("page_filter")==null)?"":result.getMetadata().get("page_filter");
String pageStatus=("null".equals(result.getMetadata().get("page_status")) || result.getMetadata().get("page_status")==null)?"":result.getMetadata().get("page_status");
String pageSearch=("null".equals(result.getMetadata().get("page_search")) || result.getMetadata().get("page_search")==null)?"":result.getMetadata().get("page_search");
String searchProject = "";
String searchOthers = "";
if("others".equals(type)){
    searchOthers = pageSearch;
} else {
    searchProject = pageSearch;
}
if (result == null) {
%>
    No Techrefresh vms found.
<% } else { %>
	<table class="table table-condensed table-nonfluid">
	<tbody>
	<tr>
    <td style="text-align:center"><b>Total</b><br/><div class="btn btn-small" onclick="filterContent('filter','all');"><h4><%=result.getMetadata().get("total")%></h4></div></td>    
    <td style="text-align:center"><b>C3 Overlay</b><br/><div class="btn btn-small" onclick="filterContent('filter','<%=TechrefreshStatus.TechrefreshVMPath.C3OverlayStandAlone.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.TechrefreshVMPath.C3OverlayStandAlone.toString())%></h4></div></td>
    <td style="text-align:center"><b>Generic</b><br/><div class="btn btn-small" onclick="filterContent('filter','<%=TechrefreshStatus.TechrefreshVMPath.GenericPool.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.TechrefreshVMPath.GenericPool.toString())%></h4></div></td>
    <td style="text-align:center"><b>Nova Migrate</b><br/><div class="btn btn-small" onclick="filterContent('filter','<%=TechrefreshStatus.TechrefreshVMPath.NovaColdMigrate.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.TechrefreshVMPath.NovaColdMigrate.toString())%></h4></div></td>                                             
    <td style="text-align:center"><b>V3</b><br/><div class="btn btn-small" onclick="filterContent('filter','<%=TechrefreshStatus.TechrefreshVMPath.V3.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.TechrefreshVMPath.V3.toString())%></h4></div></td>
    <td style="text-align:center"><b>Standalone</b><br/><div class="btn btn-small" onclick="filterContent('filter','<%=TechrefreshStatus.TechrefreshVMPath.StandAlone.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.TechrefreshVMPath.StandAlone.toString())%></h4></div></td>
    <td style="text-align:center"><b>Techrefreshed</b><br/><div class="btn btn-success btn-small" onclick="filterContent('status','<%=TechrefreshStatus.Status.Techrefreshed.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.Status.Techrefreshed.toString())%></h4></div></td>
    <td style="text-align:center"><b>Failed</b><br/><div class="btn btn-danger btn-small" onclick="filterContent('status','<%=TechrefreshStatus.Status.Failed.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.Status.Failed.toString())%></h4></div></td>
    <td style="text-align:center"><b>Scheduled</b><br/><div class="btn btn-warning btn-small" onclick="filterContent('status','<%=TechrefreshStatus.Status.Scheduled.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.Status.Scheduled.toString())%></h4></div></td>
    <td style="text-align:center"><b>Pending</b><br/><div class="btn btn-info btn-small" onclick="filterContent('status','<%=TechrefreshStatus.Status.Pending.toString()%>');"><h4><%=result.getMetadata().get(TechrefreshStatus.Status.Pending.toString())%></h4></div></td>
    </tr></tbody>
    </table>
   <div>
   <ul class="nav nav-tabs" id="myTab" role="tablist">
      <li class="nav-item <%if("tenant".equals(type)){%> active <% }%>">
        <a class="nav-link" id="home-tab" data-toggle="tab" href="#home" role="tab" aria-controls="home" aria-selected="true">Search by tenant name</a>
      </li>
      <li class="nav-item <%if("others".equals(type)){%> active <% }%>">
        <a class="nav-link" id="project-tab" data-toggle="tab" href="#project" role="tab" aria-controls="profile" aria-selected="false">Search by FQDN, IP, Status...</a>
      </li>
   </ul>
    <div class="tab-content" id="nav-tabContent">
      <div class="tab-pane fade <%if("tenant".equals(type)){%> show in active <% }%>" id="home" role="tabpanel" aria-labelledby="home-tab">
      
        <input type="text" id="vmsearchproject" value="<%=searchProject%>" class="input-xxlarge" placeholder="Project name. comma to seperate"/>
         <div class="input-prepend">
        <span class="add-on"><i class="icon-search"></i></span><input class="btn" style="display:inline;" type="button" id="searchVMProject" value="Search"/>
        </div>
       <div class="pull-right">Show <select id="recordDays" style="width:80px">
            <option value="7" <%=(7==days)?"selected":""%>>7</option>
            <option value="14" <%=(14==days)?"selected":""%>>14</option>
            <option value="30" <%=(30==days)?"selected":""%>>30</option>
            <option value="90" <%=(90==days)?"selected":""%>>90</option>
        </select>
        Days
        </div>
      </div>
      <div class="tab-pane <%if("others".equals(type)){%> show in active <% }%>" id="project" role="tabpanel" aria-labelledby="project-tab">
        <input type="text" id="vmsearch" value="<%=searchOthers%>" class="input-xxlarge" placeholder="FQDN,IP,Owner,State or Failed Reason"/>
         <div class="input-prepend">
        <span class="add-on"><i class="icon-search"></i></span><input class="btn" style="display:inline;" type="button" id="searchVM" value="Search"/>
        </div>
       <div class="pull-right">Show <select id="recordNum" style="width:80px">
            <option value="50" <%=(50==limit)?"selected":""%>>50</option>
            <option value="100" <%=(100==limit)?"selected":""%>>100</option>
            <option value="200" <%=(200==limit)?"selected":""%>>200</option>
            <option value="300" <%=(300==limit)?"selected":""%>>300</option>
            <option value="400" <%=(400==limit)?"selected":""%>>400</option>
            <option value="500" <%=(500==limit)?"selected":""%>>500</option>
            <option value="999999999" <%=(999999999==limit)?"selected":""%>>All</option>
        </select>
        Records
        </div>
      </div>
    </div>
        
  </div>
    
     <table id="myTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>FQDN</th>
        <th>IP</th>
        <th>Status</th>
        <th>State</th>
        <th>Path</th>
        <th>Project</th>
        <th>AZ</th>
        <th>Owner</th>
        <th>Date Identified</th>
        <th>Date Scheduled</th>
        <th>Date Techrefreshed</th>
        <th>Failed Reason</th>
    </tr>
    </thead>
     <tbody>
    <%
    int total=0;
    boolean more=false;
    if (result.getResult()!=null){
        more= (result.getTotalNum()>limit);
    	for (Entity entity : result.getResult()) {
    	 total++;
    	if (total<=limit){
        	//pageContext.setAttribute("entity", entity);
    %>
        <tr>
        <td style ="word-break:break-all">
         <a href="/reparo/techrefresh/vmdetail/<%=entity.get("fqdn")%>"><%=entity.get("fqdn")%></a>
          </td>
        <td style ="word-break:break-all"><%=(entity.get("ip")==null?"":entity.get("ip"))%></td>       
        <td>
       	 <% if ("Techrefreshed".equalsIgnoreCase(entity.get("status"))) { %>
                <span class="label label-success"><%=entity.get("status")%></span>
            <% } else if ("Failed".equalsIgnoreCase(entity.get("status"))) { %>
               <span class="label label-important"><%=entity.get("status")%></span>
            <% }else if ("Scheduled".equalsIgnoreCase(entity.get("status"))) { %>
               <span class="label label-warning"><%=entity.get("status")%></span>
            <% } 
            else { %>
                <span class="label label-info"><%=entity.get("status")%></span>
            <% } %>
        </td>
        <td><%=(entity.get("sub_status")==null?"":entity.get("sub_status"))%></td>
        <td><%=(entity.get("migration_path")==null?"":entity.get("migration_path"))%></td>
        <td><%=(entity.get("project_name")==null?"":entity.get("project_name"))%></td>
        <td><%=(entity.get("az")==null?"":entity.get("az"))%></td>
        <td style ="word-break:break-all"><%=(entity.get("tenants")==null?"":entity.get("tenants").substring(0,(entity.get("tenants").length()-"@ebay.com".length())))%></td>
        <td><%=(entity.get("date_created")==null?"":entity.get("date_created"))%></td>
        <td><%=(entity.get("next_step_date_scheduled")==null?(entity.get("date_scheduled")==null?"":entity.get("date_scheduled")):entity.get("next_step_date_scheduled"))%></td>
        <td>
        <% if ("Techrefreshed".equalsIgnoreCase(entity.get("status"))) { %>
        	<%=entity.get("date_modified")%>
        <%}%>
        </td>
        <td><%=(entity.get("note")==null?"":entity.get("note"))%></td>
        </tr>
    <% }}} %>
   
    </tbody>
    </table>
     <% if (total > 0) { %>
        <small>Showing <%=Integer.toString(skip + 1)%> to <%=Integer.toString(skip+(total>limit?limit:total))%></small>
    <% } %>
    <% if (more) { %>
        &nbsp; &nbsp;
        <small><a href="/reparo/techrefresh/vm?skip=<%=Integer.toString(skip + (total>limit?limit:total))%>&limit=<%=limit%>&filter=<%=pageFilter%>&status=<%=pageStatus%>">More vms...</a></small>
    <% } %>
   
<% } %>
</div>
<script type="text/javascript">
$("#myTable").tablesorter();
$("#searchVM").click(function(){
	var vmsearch = $("#vmsearch").val();
	if(vmsearch != '' && vmsearch != null) {
		window.location.href = '/reparo/techrefresh/vm?skip=0&limit=<%=limit%>&search='+encodeURI(vmsearch);
	}	
});

$("#searchVMProject").click(function(){
    var vmsearch = $("#vmsearchproject").val();
    var recordDays =  $("#recordDays").val();
    if(vmsearch != '' && vmsearch != null) {
        window.location.href = '/reparo/techrefresh/vm?searchType=project&skip=0&techrefreshInDays='+recordDays+'&search='+encodeURI(vmsearch);
    }   
});

$("#recordNum").change(function(){
	var recordNum = $("#recordNum").val();
	var vmsearch = $("#vmsearch").val();
	window.location.href = '/reparo/techrefresh/vm?skip=0&limit='+recordNum+'&search='+encodeURI(vmsearch);
});


function filterContent(name,value) {
	window.location.href = "/reparo/techrefresh/vm?"+name+"="+value+"&skip=0&limit=<%=limit%>";
}

function filterOn(status,columnHeader){
    if (status)   
		$.uiTableFilter($('#myTable'), status, [columnHeader]);
    else
        $.uiTableFilter($('#myTable'), '');
}
</script> 
<%@include file="../../apifooter.jsp"%>
