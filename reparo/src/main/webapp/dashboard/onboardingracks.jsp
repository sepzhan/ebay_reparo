<%@page import="java.util.ArrayList"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@page import="java.util.Date" %>
<%@page import="com.google.gson.Gson" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="java.util.Calendar" %>

<%@include file="../header.jsp"%>

<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquery.qtip.min.css" />
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquery-ui2.css">

<script type="text/javascript" src="/js/<%=PaasContext.getBuildId()%>/jquery.qtip.min.js"></script>
<script type="text/javascript" src="/js/<%=PaasContext.getBuildId()%>/raphael-min.js"></script>
<script type="text/javascript" src="/js/<%=PaasContext.getBuildId()%>/chronoline.js"></script>
<script type="text/javascript" src="/js/<%=PaasContext.getBuildId()%>/jquery-ui.js"></script>
<script>
$( function() {
  $( "#start" ).datepicker({ dateFormat: 'yy-mm-dd' });
  $( "#end" ).datepicker({ dateFormat: 'yy-mm-dd' });
} );
</script>



<style>
.chronoline-wrapper {
    position: relative;
}
.chronoline-wrapper * {
   -moz-user-select: -moz-none;
   -khtml-user-select: none;
   -webkit-user-select: none;
   user-select: none;
}
.chronoline-canvas {
    overflow: hidden;
    position: relative;
    width: 100%;
}
.chronoline-canvas > svg {
    position: relative;
}
.chronoline-wrapper:hover > .chronoline-left,
.chronoline-wrapper:hover > .chronoline-right {
    display: block;
}
.chronoline-left,
.chronoline-right {
    display: none;
    *display: block;
    top: 0;
    position: absolute;
    width: 20px;
    opacity: 0.6;
    filter: alpha(opacity=60);
    background-color: #000000;
    cursor: pointer;
}
.chronoline-left:hover,
.chronoline-right:hover {
    opacity: 1;
    filter: alpha(opacity=100);
    background-color: #0055e1;
}
.chronoline-left {
    left: 0;
}
.chronoline-right {
    right: 0;
}
.chronoline-left-icon,
.chronoline-right-icon {
    background: url("sprites.png") no-repeat scroll 0px 0 transparent;
    height: 15px;
    width: 10px;
    cursor: pointer;
    margin: 0 auto;
}
.chronoline-right-icon {
    background-position: -10px 0;
}
.tooltip-style {
    font-size: 12px;
    background-color: #222222;
    color: #ffffff;
    border-radius: 2px;
    max-width: 300px;
}

.chronoline-draggable {
  cursor:hand;
  cursor:grab;
  cursor:-moz-grab;
  cursor:-webkit-grab;
}

.chronoline-draggable.dragging {
  cursor:grabbing;
  cursor:-moz-grabbing;
  cursor:-webkit-grabbing;
}

table.tablesorter thead tr .header {
    background-image: url();
    padding-left: 4px;
}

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

.bs-docs-example.add-more-rack-container:after {
	content: "Predefine More Racks";
}

.bs-docs-description {
	position: relative;
	margin: 0 0 20px 0;
	padding: 10px 10px 10px 10px;
	*padding-top: 19px;
	background-color: #fff;
	border: 1px solid #ddd;
	-webkit-border-radius: 4px;
	-moz-border-radius: 4px;
	border-radius: 4px;
}

.predefine-table-tr-highlight {
   background-color: #E0F0D9;
}
.predefine-table-tr-highlight td{
   background-color: #E0F0D9;
}
.popover {
    max-width: 60%;    
}

</style>


<jsp:include page="navbar.jsp">
<jsp:param name="header" value="racks" />
</jsp:include>

<%  
	EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
	String filter = (it==null?null:it.getFilter());
	String labels = (it==null?null:it.getLabel());
	String[] labelList={"Delayed Delivery","Faulty hardware","Incomplete Bootstrap","Infrastructure (Change or Non Complete)","Location Change","Resources"};
	if(StringUtils.isNotBlank(labels)){
		labelList = labels.split(";");
	}
	String startDate = null;
	String endDate = null;
	SimpleDateFormat sdf3 = new SimpleDateFormat("yyyy-MM-dd");
	Calendar c = Calendar.getInstance();
	c.setTime(new Date());
	c.add(Calendar.DATE, -7); 
	String sevenDay = sdf3.format(c.getTime());
	c.setTime(new Date());
	c.add(Calendar.DATE, -30); 
	String thirtyDay = sdf3.format(c.getTime());
	String td = sdf3.format(new Date());
	boolean reportmode = false;
	if(StringUtils.isNotBlank(filter)&&filter.indexOf("$$")>-1){
	 	reportmode = true;
	 	startDate = filter.substring(0, filter.indexOf("$$"));
		endDate = filter.substring(filter.indexOf("$$")+2);
	}else if(StringUtils.isNotBlank(filter)&&filter.indexOf("##")>-1) {
		startDate = filter.substring(0, filter.indexOf("##"));
		endDate = filter.substring(filter.indexOf("##")+2);
	}
%>

<form action="/reparo/racks/onboardingracks">
<%if(reportmode){%>
<input type="hidden" name="report" value="true"/>
<%}%>
<table border=0>
<tr><td>
<%if(reportmode){%>SLA Date <%}else{%>Rqsvr Open <%} %>From: <input type="text"  name="start" value="<%=startDate%>"  style="width:100px;margin:0;" id="start">&nbsp;&nbsp;To: <input style="width:100px;margin:0;" type="text" value="<%=endDate%>" name="end" id="end">&nbsp;&nbsp;<button type="submit">Search</button>   <%if(reportmode){%>&nbsp;&nbsp;<button onclick="setTime(7);">Last 7 days</button> &nbsp;&nbsp;<button onclick="setTime(30);">Last 30 days</button><%} %>
</td></tr>
</table>
</form>
<div class="resultdata" id="main_result_data_div">

<%
SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
SimpleDateFormat sdf2 = new SimpleDateFormat("MM/dd/yyyy");
Date now= new Date(); 
Date past= new Date(now.getTime()-90*3600*1000*24L);



EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    <b>No Racks found.</b>
<% } else { 
	int indexedRackCount = result.countContains("rack_id");
	if(!reportmode){
	%>
	
    <table id="rack-bar-data-table" class="table table-condensed table-nonfluid" style="margin-left:-5px;"><tbody>
    <tr>
	    <td style="text-align:left"><b>Progress</b><a href="#" data-html="true" data-toggle="popover" data-trigger="focus" data-content="The working status for a onboarding rack. Rcv&PCfg means still working on network preconfigure but rack has arrived. UnRcv&PCfg means working on network preconfigure and rack hasn't arrived. 
	    Rcv&PCab means still working on Precabling but rack has arrived. UnRcv&PCab means working on Precabling and rack hasn't arrived. UnRcv means preconfig/precabling all done but pending on receiving rack. ScMvIn means working on scanmoveinstall step. PlVsIn means working on planvsinstall step. ConfigTor, RackValid and Bootstrap are the 3 jobs reparo will run to config and verify." title="Progress Status" ><i class="icon-question-sign"></i></a></td>	    	    	    	    	    
	    <td style="text-align:center"><small><b>RQSVR</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'RQSVR Opened', ['Status']);"><h4><%=result.countEntities("overall_status", "RQSVR Opened")%></h4></div></td>	    
	    <td style="text-align:center"><small><b>UnRcv&PCfg</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Wait for receive (Network Preconfigure Open/In Progress)', ['Status']);"><h4><%=result.countEntities("overall_status", "Wait for receive (Network Preconfigure Open/In Progress)")%></h4></div></td>	    
	    <td style="text-align:center"><small><b>UnRcv&PCab</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Wait for receive (Network Precabling Open/In Progress)', ['Status']);"><h4><%=result.countEntities("overall_status", "Wait for receive (Network Precabling Open/In Progress)")%></h4></div></td>	    
	    <td style="text-align:center"><small><b>UnRcv</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Wait for receive (Network Preconfigure/Precabling Done)', ['Status']);"><h4><%=result.countEntities("overall_status", "Wait for receive (Network Preconfigure/Precabling Done)")%></h4></div></td>
	    <td style="text-align:center"><small><b>Rcv&PCfg</b></small><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'Received (Network Preconfigure Open/In Progress)', ['Status']);"><h4><%=result.countEntities("overall_status", "Received (Network Preconfigure Open/In Progress)")%></h4></div></td>
	    <td style="text-align:center"><small><b>Rcv&PCab</b></small><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'Received (Network Precabling Open/In Progress)', ['Status']);"><h4><%=result.countEntities("overall_status", "Received (Network Precabling Open/In Progress)")%></h4></div></td>
	    <td style="text-align:center"><small><b>ScMvIn</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'ScanMoveInstalling', ['Status']);"><h4><%=result.countEntities("overall_status", "ScanMoveInstalling")%></h4></div></td>
	    <td style="text-align:center"><small><b>PlVsIn</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'PlanVsInstalling', ['Status']);"><h4><%=result.countEntities("overall_status", "PlanVsInstalling")%></h4></div></td>
	    <td style="text-align:center"><small><b>ConfigTor</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Configuring Tor', ['Status']);"><h4><%=result.countEntities("overall_status", "Configuring Tor")%></h4></div></td>
	    <td style="text-align:center"><small><b>RackValid</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Reparo Rack Validating', ['Status']);"><h4><%=result.countEntities("overall_status", "Reparo Rack Validating")%></h4></div></td>
	    <td style="text-align:center"><small><b>Bootstrap</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Reparo Bootstrapping', ['Status']);"><h4><%=result.countEntities("overall_status", "Reparo Bootstrapping")%></h4></div></td>
	    <td style="text-align:center"><small><b>Completed</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Completed', ['Status']);"><h4><%=result.countEntities("overall_status", "Completed")%></h4></div></td>
	</tr>
	
	<tr>
	    <td style="text-align:center"><b>SLA Status</b><a href="#" data-html="true" data-toggle="popover" data-trigger="focus" data-content="OOSLA means it take more than 5 days to process an onboarding rack after it arrives to data center" title="SLA Status" ><i class="icon-question-sign"></i></a></td><td style="text-align:center"><small><b>OOSLA</b></small><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'true', ['OOSLA']);"><h4><%=result.countEntities("oosla", "true")%></h4></div></td>
	    <td style="text-align:center"><small><b>In SLA</b></small><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), 'false', ['OOSLA']);"><h4><%=result.countEntities("oosla", "false")%></h4></div></td>
	    <td colspan="10"></td>	    	    	    	    	    	    	    	    	    
	</tr>


	<tr style="text-align:left"><td><b>RR Label</b></td>
		<%
        Map<String, Integer> resourcemap = result.getMap("rr_label", true, false);
        if (resourcemap != null) {
            TreeSet<String> sorted = new TreeSet(resourcemap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = resourcemap.get(key);
                num++;
                if (num > 14) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '<%=key%>', ['RR']);"><h4><%=count%></h4></div></td>
		<%
	        }
	    }
		%>
	</tr>
    
    <tr style="text-align:left"><td><b>Data Center</b></td>
		<%
        Map<String, Integer> dcmap = result.getMap("data_center", true, false);
        if (dcmap != null) {
            TreeSet<String> sorted = new TreeSet(dcmap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = dcmap.get(key);
                num++;
                if (num > 14) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '<%=key%>', ['DC']);"><h4><%=count%></h4></div></td>
		<%
	        }
	    }
		%>
	</tr>
	
	
	<tr>
	    <td style="text-align:left"><b>Alert</b><a href="#" data-html="true" data-toggle="popover" data-trigger="focus" data-content="alert detected means, the process on this step has completed but following step not triggered in time(>12 hours)." title="Alert Status" ><i class="icon-question-sign"></i></a></td>	    	    	    	    	    
	    <td style="text-align:center"><small><b>ConfigTor</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Configuring Tor', ['Alert']);"><h4><%=result.countEntities("alert_stage", "Configuring Tor")%></h4></div></td>
	    <td style="text-align:center"><small><b>RackValid</b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Reparo Rack Validating', ['Alert']);"><h4><%=result.countEntities("alert_stage", "Reparo Rack Validating")%></h4></div></td>	    
	</tr>
	
	</tbody>
    </table>    
	<%}else{%>
		<b>Total <%=indexedRackCount%> OOSLA rack(s) found:</b> &nbsp;&nbsp;<button style="font-size : 12px;" onclick="fnExcelReport();">download</button>    
		<hr style="margin-top: 13px;margin-bottom: 5px;"/><input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onclick="if(this.checked){$.uiTableFilter($('#dTable'), 'true', ['InProgress']);}else{$('#dTable tr').each(function() {$(this).show()});}">&nbsp;Show InProgress Only</input>		
	<%}%>

	<script>	
	function setTime(days) {
		var s = document.getElementById("start");
		if(days==7){	    	    	
	    	s.value = '<%=sevenDay%>';
		}else if(days==30){	    	
	    	s.value = '<%=thirtyDay%>';
		}
		var e = document.getElementById("end");
    	e.value = '<%=td%>';
    }
	
	
	function fnExcelReport()
	{
	    var tab_text="<table border='2px'><tr bgcolor='#87AFC6'>";
	    var textRange; var j=0;
	    tab = document.getElementById('dTable'); // id of table

	    for(j = 0 ; j < tab.rows.length ; j++) 
	    {     
	        tab_text=tab_text+tab.rows[j].innerHTML+"</tr>";
	        //tab_text=tab_text+"</tr>";
	    }

	    tab_text=tab_text+"</table>";
	    tab_text= tab_text.replace(/<A[^>]*>|<\/A>/g, "");//remove if u want links in your table
	    tab_text= tab_text.replace(/<img[^>]*>/gi,""); // remove if u want images in your table
	    tab_text= tab_text.replace(/<input[^>]*checked[^>]*checked[^>]*>/gi, "yes"); // reomves input params
	    tab_text= tab_text.replace(/<input[^>]*checked[^>]*>/gi, "no"); // reomves input params
	    tab_text= tab_text.replace(/<textarea[^>]*>([^<]*)<\/textarea>/gmi, "$1"); // reomves input params

	    var ua = window.navigator.userAgent;
	    var msie = ua.indexOf("MSIE "); 

	    if (msie > 0 || !!navigator.userAgent.match(/Trident.*rv\:11\./))      // If Internet Explorer
	    {
	        txtArea1.document.open("txt/html","replace");
	        txtArea1.document.write(tab_text);
	        txtArea1.document.close();
	        txtArea1.focus(); 
	        sa=txtArea1.document.execCommand("SaveAs",true,"Say Thanks to Sumit.xls");
	    }  
	    else                 //other browser not tested on IE 11
	    var blob = new Blob([tab_text], {type : 'application/vnd.ms-excel'});
	    var uri = URL.createObjectURL(blob);
	    var link = document.createElement("a");    
	    link.href = uri;
	    link.style = "visibility:hidden";
	    link.download = "report.xls";
	    document.body.appendChild(link);
	    link.click();
	    document.body.removeChild(link);

	}
	
	$(function(){
	    // Enables popover
	    $("[data-toggle=popover]").popover();
	});
	
	
	$(function() {
	  $('input[name="daterange"]').daterangepicker({
	    opens: 'left'
	  }, function(start, end, label) {
	    console.log("A new date selection was made: " + start.format('YYYY-MM-DD') + ' to ' + end.format('YYYY-MM-DD'));
	  });
	});
	
	</script>
    

	
    <font size="1" >
    <table id="dTable" class="tablesorter table table-bordered table-condensed">
    <thead><tr bgcolor="#cdeef5"><th onclick="closeall();">Rack</th><th onclick="closeall();">RR</th><th onclick="closeall();">StartDate</th>
    <th width="30%" onclick="closeall();">Status</th><%if(!reportmode){%><th onclick="closeall();">OOSLA</th><%}else{%><th onclick="closeall();">Ticket</th><%}%><%if(!reportmode){%><th onclick="closeall();">RQSVR</th><th onclick="closeall();">SWPFA</th><%}%>
    <%if(!reportmode){%><th onclick="closeall();">LGSRV</th><%}%><th onclick="closeall();">Received</th><%if(reportmode){%><th nowrap onclick="closeall();">Total Duration</th><%}%>
    <th onclick="closeall();">PreCfg(After)</th><th onclick="closeall();">PreCab(After) </th>
    <th onclick="closeall();" class="filter-parsed">SMI</th><th onclick="closeall();">PVSI</th><th onclick="closeall();">ConfigTor</th>
    <th onclick="closeall();">RackValidate</th>        
    <th onclick="closeall();">Bootstrap</th>
    <%if(!reportmode){%>
    <th style="display:none" onclick="closeall();">Alert</th>
    <%}else{%>   
    <th onclick="closeall();">Excused / Reason</th>
    <th onclick="closeall();">Comment</th>
    <th style="display:none" onclick="closeall();">InProgress</th>
    <%} %> 
    </tr></thead><tbody>

    <%     
    for (int i=0; i<result.getResult().size(); i++) {
    	Entity entity = result.getResult().get(i);
    	boolean PreCfgOosla = false;
    	boolean PreCabOosla = false;
    	boolean SmiOosla = false;
    	boolean PvsiOosla = false;
    	boolean ConfigTorOosla = false;
    	boolean RackValidateOosla = false;
    	boolean BootstrapOosla = false;
    	
    %>
    
        <tr id="tr<%=i%>" ><td><%=entity.get("rack_id") %><hr style="margin-top: 0em;margin-bottom: 0em;"/><img id="image<%=i%>" src="/img/<%=PaasContext.getBuildId()%>/down.png" onclick='opentr(this,<%=i%>);changestatus(<%=i%>,<%=new Gson().toJson(entity.getAll())%>);' />
        <%if(!reportmode){%><img src="/img/<%=PaasContext.getBuildId()%>/refresh.png" onclick="opentr(this,<%=i%>);refresh(<%=i%>,'<%=entity.get("rack_id")%>');" />&nbsp;<%}%><img id="imagenew<%=i%>" src="/img/<%=PaasContext.getBuildId()%>/ellipsis.png" onclick='opentr(this,<%=i%>);changestatus2(<%=i%>,<%=new Gson().toJson(entity.getAll())%>);' /></td>
        <td><%=entity.get("rr_label") %></td>        
        <td nowrap><%=entity.get("rqsvr_open_time").substring(0,10) %></td>
        <td><%=entity.get("overall_status") %><%if(entity.get("last_message")!=null){%><a href="#/" data-html="true" data-toggle="popover" data-trigger="focus" data-content="<%=entity.get("last_message")%>" title="Comments In Overdue Tickets" ><i class="icon-envelope"></i></a><%}%></td>
        <%if(!reportmode){%>
        <td <%="true".equalsIgnoreCase(entity.get("oosla"))==true?"style='background-color:red'":""%>><%=entity.get("oosla") %></td>
        <%}else{%>
        <td nowrap><a href="https://jirap.corp.ebay.com/browse/<%=entity.get("ticket_id") %>"><%=(StringUtils.isBlank(entity.get("ticket_id_status"))||"null".equalsIgnoreCase(entity.get("ticket_id_status")))?"":entity.get("ticket_id_status")%></a></td>
        <%}%>
        <%if(!reportmode){%>
        <td><%=entity.get("rqsvr_duration") %></td>        
        <td><%=entity.get("swpfa_traffic_duration") %>(T)<hr style="margin-top: 0em;margin-bottom: 0em;"/><%=entity.get("swpfa_mgmt_duration") %>(M)</td>
        <%}%> 
        <%if(!reportmode){%>
        <td><%=entity.get("lgsrv_duration") %></td>
        <%}%>
        <td nowrap><%=(entity.get("rack_arrive_time")!=null&&!"n/a".equalsIgnoreCase(entity.get("rack_arrive_time"))&&!"null".equalsIgnoreCase(entity.get("rack_arrive_time")))?entity.get("rack_arrive_time").substring(0,10):"--"%></td>
        <%if(reportmode){%>
        <td <%="true".equalsIgnoreCase(entity.get("oosla"))?"style='background-color:red'":""%>><%=entity.get("onboarding_duration_after_receive") %></td>
        <%}%>
        <td <%="true".equalsIgnoreCase(entity.get("precfg_oosla"))?"style='background-color:red'":""%>><%=entity.get("preconfig_duration_after_receive") %></td>
        <td <%="true".equalsIgnoreCase(entity.get("precab_oosla"))?"style='background-color:red'":""%>><%=entity.get("precabling_duration_after_receive") %></td>                       
        <td <%="true".equalsIgnoreCase(entity.get("smi_oosla"))?"style='background-color:red'":""%>><%=entity.get("smi_duration_after_receive") %></td>
        <td <%="true".equalsIgnoreCase(entity.get("pvsi_oosla"))?"style='background-color:red'":""%>><%=entity.get("pvi_duration_after_receive") %></td>
        <td <%="true".equalsIgnoreCase(entity.get("configtor_oosla"))?"style='background-color:red'":""%>><%=entity.get("configtor_duration_after_receive") %></td>
        <td <%="true".equalsIgnoreCase(entity.get("validaterack_oosla"))?"style='background-color:red'":""%>><%=entity.get("validaterack_duration_after_receive") %></td>
        <td <%="true".equalsIgnoreCase(entity.get("bootstrap_oosla"))?"style='background-color:red'":""%>><%=entity.get("bootstrap_duration_after_receive") %></td>
        <%if(!reportmode){%>
        <td style="display:none"><%=entity.get("alert_stage") %></td>
        <%}else{%>
        <td nowrap>
        <%if("true".equalsIgnoreCase(entity.get("precfg_oosla"))){%>
        	PreCfg&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=entity.get("rack_id")%>','precfg',this.checked);" <%="1".equalsIgnoreCase(entity.get("excuse_precfg_oosla"))?"checked":""%>/>&nbsp;
        	 <select id="lableselector" style="margin-top: 0em;margin-bottom: 0em;height:1.5em;width:150px;font-size: 10px;padding-top:0px;padding-bottom:1px;" onchange="if(this.value=='+'){var input = prompt('please input a new lable'); addlable(this,input);}saveExcuseLabel('<%=entity.get("rack_id")%>','precfg',this.value);">
        	 <option value="none">--</option><%for(int ct=0; ct<labelList.length; ct++){%><option value="<%=labelList[ct]%>" <%=labelList[ct].equalsIgnoreCase(entity.get("excuse_precfg_label"))?"selected":""%>><%=labelList[ct]%></option><%}%>
        	 <option value="+" >+...</option></select><br/><br/>
        	 
        <%}%>
        <%if("true".equalsIgnoreCase(entity.get("precab_oosla"))){%>
        	PreCab&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=entity.get("rack_id")%>','precab',this.checked);" <%="1".equalsIgnoreCase(entity.get("excuse_precab_oosla"))?"checked":""%>/>&nbsp;
        	 <select id="lableselector" style="margin-top: 0em;margin-bottom: 0em;height:1.5em;width:150px;font-size: 10px;padding-top:0px;padding-bottom:1px;" onchange="if(this.value=='+'){var input = prompt('please input a new lable'); addlable(this,input);}saveExcuseLabel('<%=entity.get("rack_id")%>','precab',this.value);">
        	 <option value="none">--</option><%for(int ct=0; ct<labelList.length; ct++){%><option value="<%=labelList[ct]%>" <%=labelList[ct].equalsIgnoreCase(entity.get("excuse_precab_label"))?"selected":""%>><%=labelList[ct]%></option><%}%>
        	 <option value="+" >+...</option></select><br/><br/>
        <%}%>
        <%if("true".equalsIgnoreCase(entity.get("smi_oosla"))){%>
        	SMI&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=entity.get("rack_id")%>','smi',this.checked);" <%="1".equalsIgnoreCase(entity.get("excuse_smi_oosla"))?"checked":""%>/>&nbsp;
        	 <select id="lableselector" style="margin-top: 0em;margin-bottom: 0em;height:1.5em;width:150px;font-size: 10px;padding-top:0px;padding-bottom:1px;" onchange="if(this.value=='+'){var input = prompt('please input a new lable'); addlable(this,input);}saveExcuseLabel('<%=entity.get("rack_id")%>','smi',this.value);">
        	 <option value="none">--</option><%for(int ct=0; ct<labelList.length; ct++){%><option value="<%=labelList[ct]%>" <%=labelList[ct].equalsIgnoreCase(entity.get("excuse_smi_label"))?"selected":""%>><%=labelList[ct]%></option><%}%>
        	 <option value="+" >+...</option></select><br/><br/>
        <%}%>
        <%if("true".equalsIgnoreCase(entity.get("pvsi_oosla"))){%>
        	PVSI&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=entity.get("rack_id")%>','pvsi',this.checked);" <%="1".equalsIgnoreCase(entity.get("excuse_pvsi_oosla"))?"checked":""%>/>&nbsp;
        	 <select id="lableselector" style="margin-top: 0em;margin-bottom: 0em;height:1.5em;width:150px;font-size: 10px;padding-top:0px;padding-bottom:1px;" onchange="if(this.value=='+'){var input = prompt('please input a new lable'); addlable(this,input);}saveExcuseLabel('<%=entity.get("rack_id")%>','pvsi',this.value);">
        	 <option value="none">--</option><%for(int ct=0; ct<labelList.length; ct++){%><option value="<%=labelList[ct]%>" <%=labelList[ct].equalsIgnoreCase(entity.get("excuse_pvsi_label"))?"selected":""%>><%=labelList[ct]%></option><%}%>
        	 <option value="+" >+...</option></select><br/><br/>
        <%}%>
        <%if("true".equalsIgnoreCase(entity.get("configtor_oosla"))){%>
        	ConfigTor&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=entity.get("rack_id")%>','configtor',this.checked);" <%="1".equalsIgnoreCase(entity.get("excuse_configtor_oosla"))?"checked":""%>/>&nbsp;
        	 <select id="lableselector" style="margin-top: 0em;margin-bottom: 0em;height:1.5em;width:150px;font-size: 10px;padding-top:0px;padding-bottom:1px;" onchange="if(this.value=='+'){var input = prompt('please input a new lable'); addlable(this,input);}saveExcuseLabel('<%=entity.get("rack_id")%>','configtor',this.value);">
        	 <option value="none">--</option><%for(int ct=0; ct<labelList.length; ct++){%><option value="<%=labelList[ct]%>" <%=labelList[ct].equalsIgnoreCase(entity.get("excuse_configtor_label"))?"selected":""%>><%=labelList[ct]%></option><%}%>
        	 <option value="+" >+...</option></select><br/><br/>
        <%}%>
        <%if("true".equalsIgnoreCase(entity.get("validaterack_oosla"))){%>
        	RackValidate&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=entity.get("rack_id")%>','validaterack',this.checked);" <%="1".equalsIgnoreCase(entity.get("excuse_validaterack_oosla"))?"checked":""%>/>&nbsp;
        	 <select id="lableselector" style="margin-top: 0em;margin-bottom: 0em;height:1.5em;width:150px;font-size: 10px;padding-top:0px;padding-bottom:1px;" onchange="if(this.value=='+'){var input = prompt('please input a new lable'); addlable(this,input);}saveExcuseLabel('<%=entity.get("rack_id")%>','validaterack',this.value);">
        	 <option value="none">--</option><%for(int ct=0; ct<labelList.length; ct++){%><option value="<%=labelList[ct]%>" <%=labelList[ct].equalsIgnoreCase(entity.get("excuse_validaterack_label"))?"selected":""%>><%=labelList[ct]%></option><%}%>
        	 <option value="+" >+...</option></select><br/><br/>
        <%}%>
        <%if("true".equalsIgnoreCase(entity.get("bootstrap_oosla"))){%>
        	Bootstrap&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=entity.get("rack_id")%>','bootstrap',this.checked);" <%="1".equalsIgnoreCase(entity.get("excuse_bootstrap_oosla"))?"checked":""%>/>&nbsp;
        	 <select id="lableselector" style="margin-top: 0em;margin-bottom: 0em;height:1.5em;width:150px;font-size: 10px;padding-top:0px;padding-bottom:1px;" onchange="if(this.value=='+'){var input = prompt('please input a new lable'); addlable(this,input);}saveExcuseLabel('<%=entity.get("rack_id")%>','bootstrap',this.value);">
        	 <option value="none">--</option><%for(int ct=0; ct<labelList.length; ct++){%><option value="<%=labelList[ct]%>" <%=labelList[ct].equalsIgnoreCase(entity.get("excuse_bootstrap_label"))?"selected":""%>><%=labelList[ct]%></option><%}%>
        	 <option value="+" >+...</option></select>
        <%}%>
        </td>
        <td><textarea rows="10" onblur="saveComments('<%=entity.get("rack_id")%>',this.value);"><%=StringUtils.defaultString(entity.get("oosla_reason"))%></textarea></td>
        <td style="display:none"><%=entity.get("inprogress") %></td>
        <%} %>
        </tr>    
    <% } %>
    </tbody>    
    </table>
    </font>
    </div>
    
    <script type="text/javascript"> 	    
        function addlable(sel, value){
        	var input = document.getElementsByTagName("select");
            var inputList = Array.prototype.slice.call(input);
            for(i = 0;i < inputList.length; i++)
            {
            	var labelSelect = inputList[i];            	
            	var abc = labelSelect.options[labelSelect.options.length-1] = new Option(value, value);            	
            	labelSelect.options[labelSelect.options.length] = new Option("+...", "+");
            }
            sel.options[sel.options.length-2].selected="true";
            
            
            $.ajax({
	            type:"POST",
	            url :"/reparo/racks/saveooslalabel",
	            data: JSON.stringify({'label':value}),
	            contentType: "application/json",
	            beforeSend:function(){
	               
	            },
	            success:function(data){
	            	if(data.status.statusCode == 200) {
	                	
	                }else{
	                	alert('label add failed '+label);              	
	                } 
	            },
	            complete: function(XMLHttpRequest, textStatus){
	                
	            },
	            error: function(){
	                
	            }
	         });	
            
        }
	    function opentr(el,i) {
	    	var div = document.getElementById('target'+i);
	    	if(div!=null){
	    		return;
	    	}
	        var currTR = el.parentNode.parentNode;
	        var newTR = document.createElement("tr");
	        newTR.innerHTML = '<td class="divtd" colspan="17"><div style="width:100%; display:none" id="target'+i+'" class="timeline-tgt"></div></td>';
	        currTR.parentNode.insertBefore(newTR, currTR.nextSibling);
	    }
	    
	    function closeall() {
	    	var elements = document.getElementsByClassName("divtd");
	    	while(elements.length>0){
	    		var row = elements[0].parentNode;
		    	row.parentNode.removeChild(row);	
		    	elements = document.getElementsByClassName("divtd");
	    	}		    
	    }
	    
	    function refresh(i,rackid){
	    	var temp = document.getElementById('tr'+i).innerHTML;
	    	document.getElementById('tr'+i).innerHTML='<td colspan="17">'+rackid+' Refreshing...</td>';
	    	document.getElementById('target'+i).style.display='none';
	    	document.getElementById('target'+i).innerHTML='';
        	$.get("/reparo/racks/onboardingracks?output=json<%if(reportmode){%>&report=true<%}%>&rackid="+rackid, function(data){        		
                if(data.status.statusCode == 200) {
                    var entity = data.result.result[0];
                    var obj = eval(entity);                    
                    var resultHTML = '<td>'+obj["rack_id"]+'<hr style="margin-top: 0em;margin-bottom: 0em;"/><img id="image'+i+'" src="/img/<%=PaasContext.getBuildId()%>/down.png" onclick="opentr(this,'+i+');changestatus('+i+','+obj+');" />'+
                    ' <img src="/img/<%=PaasContext.getBuildId()%>/refresh.png" onclick="opentr(this,'+i+');refresh('+i+',\''+obj[("rack_id")]+'\');" />&nbsp;<img id="imagenew'+i+'" src="/img/<%=PaasContext.getBuildId()%>/ellipsis.png" onclick="opentr(this,'+i+');changestatus2('+i+','+obj+');" /></td><td>'+obj["rr_label"]+
                    '</td><td nowrap>'+obj["rqsvr_open_time"].substring(0,10)+'</td><td>'+obj["overall_status"]+((obj["last_message"]==null || obj["last_message"]=='null')?'':
                    ('<a href="#/" data-html="true" data-toggle="popover" data-trigger="focus" data-content="'+obj["last_message"]+'" title="Last Message In Ticket" ><i class="icon-envelope"></i></a>'))+'</td><%if(!reportmode){%><td'+(obj["oosla"]=="true"?" style='background-color:red'>":">")+obj["oosla"]+'</td><td>'+obj["rqsvr_duration"]+'</td><td>'+obj["swpfa_traffic_duration"]+'(T)<hr style="margin-top: 0em;margin-bottom: 0em;"/>'+obj["swpfa_mgmt_duration"]+
                    '(M)</td><%}else{%><td nowrap><a href="https://jirap.corp.ebay.com/browse/'+obj["ticket_id"]+'">'+(obj["ticket_id_status"]==null?"":obj["ticket_id_status"])+
                    	'</a></td><%}%><%if(!reportmode){%><td>'+obj["lgsrv_duration"]+'</td><%}%><td nowrap>'+
                    ((obj["rack_arrive_time"]!=null&&"n/a"!=obj["rack_arrive_time"].toLowerCase()&&"null"!=obj["rack_arrive_time"].toLowerCase())?obj["rack_arrive_time"].substring(0,10):'--')+
                    '</td><td '+(obj["precfg_oosla"]=="true"?" style='background-color:red'>":">")+obj["preconfig_duration_after_receive"]+
                    '</td><td '+(obj["precab_oosla"]=="true"?" style='background-color:red'>":">")+obj["precabling_duration_after_receive"]+
                    '</td><td '+(obj["smi_oosla"]=="true"?" style='background-color:red'>":">")+obj["smi_duration_after_receive"]+
                    '</td><td '+(obj["pvsi_oosla"]=="true"?" style='background-color:red'>":">")+obj["pvi_duration_after_receive"]+
                    '</td><td '+(obj["configtor_oosla"]=="true"?" style='background-color:red'>":">")+obj["configtor_duration_after_receive"]+
                    '</td><td '+(obj["validaterack_oosla"]=="true"?" style='background-color:red'>":">")+obj["validaterack_duration_after_receive"]+
                    '</td><td '+(obj["bootstrap_oosla"]=="true"?" style='background-color:red'>":">")+obj["bootstrap_duration_after_receive"]+
                    <%if(reportmode){%>'</td><td nowrap>'+
                    	(obj["precfg_oosla"]=="true"?('PreCfg&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse(\''+obj["rack_id"]+'\',\'precfg\',this.checked);" '+(obj["excuse_precfg_oosla"]=="1"?'checked':'')+'/><br/>'):'')+
                        (obj["precab_oosla"]=="true"?('PreCab&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse(\''+obj["rack_id"]+'\',\'precab\',this.checked);" '+(obj["excuse_precab_oosla"]=="1"?'checked':'')+'/><br/>'):'')+
						(obj["smi_oosla"]=="true"?('SMI&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse(\''+obj["rack_id"]+'\',\'smi\',this.checked);" '+(obj["excuse_smi_oosla"]=="1"?'checked':'')+'/><br/>'):'')+
						(obj["pvsi_oosla"]=="true"?('PVSI&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse(\''+obj["rack_id"]+'\',\'pvsi\',this.checked);" '+(obj["excuse_pvsi_oosla"]=="1"?'checked':'')+'/><br/>'):'')+
						(obj["configtor_oosla"]=="true"?('ConfigTor&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse(\''+obj["rack_id"]+'\',\'configtor\',this.checked);" '+(obj["excuse_configtor_oosla"]=="1"?'checked':'')+'/><br/>'):'')+
						(obj["validaterack_oosla"]=="true"?('RackValidate&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse(\''+obj["rack_id"]+'\',\'validaterack\',this.checked);" '+(obj["excuse_validaterack_oosla"]=="1"?'checked':'')+'/><br/>'):'')+
						(obj["bootstrap_oosla"]=="true"?('Bootstrap&nbsp;<input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse(\''+obj["rack_id"]+'\',\'bootstrap\',this.checked);" '+(obj["excuse_bootstrap_oosla"]=="1"?'checked':'')+'/><br/>'):'')+
                    '</td><td><textarea rows="10" onblur="saveComments(\''+obj["rack_id"]+'\',this.value);">'+((obj["oosla_reason"]!=null && obj["oosla_reason"]!="")?obj["oosla_reason"]+"</textarea>":"</textarea>")+
                    '</td><td style="display:none">'+obj["inprogress"]+<%}%>'</td>';
                    document.getElementById('tr'+i).innerHTML=resultHTML;
                    document.getElementById('image'+i).onclick = function(){opentr(this,i);changestatus(i,entity);};
                    document.getElementById('imagenew'+i).onclick = function(){opentr(this,i);changestatus2(i,entity);};
                    document.getElementById('target'+i).style.display = "inline-block";
          		    randor(i,entity);
          		    document.getElementById('image'+i).src='/img/<%=PaasContext.getBuildId()%>/up.png';
          		  	$("[data-toggle=popover]").popover(); 
                }else{
                	alert('refresh failed');
                	document.getElementById('tr'+i).innerHTML=temp;
                }
                
        	});
        	
        }
	    
	    function saveComments(rackid, value){
	    	
	    	
	    	$.ajax({
	            type:"POST",
	            url :"/reparo/racks/saveooslacomments",
	            data: JSON.stringify({'comments':value,'rackid':rackid}),
	            contentType: "application/json",
	            beforeSend:function(){
	               
	            },
	            success:function(data){
	            	if(data.status.statusCode == 200) {
	                	
	                }else{
	                	alert('comments change save failed on rack '+rackid);              	
	                } 
	            },
	            complete: function(XMLHttpRequest, textStatus){
	                
	            },
	            error: function(){
	                
	            }
	         });	    	
        	
        }
	    
		function saveExcuse(rackid, type, value){
	    	$.ajax({
	            type:"POST",
	            url :"/reparo/racks/saveooslaexcuse",
	            data: JSON.stringify({'type':type,'excuse':value,'rackid':rackid}),
	            contentType: "application/json",
	            beforeSend:function(){
	               
	            },
	            success:function(data){
	            	if(data.status.statusCode == 200) {
	                	
	                }else{
	                	alert('excuse status change save failed on rack '+rackid);              	
	                } 
	            },
	            complete: function(XMLHttpRequest, textStatus){
	                
	            },
	            error: function(){
	                
	            }
	         });	    	
        	
        }
		
		function saveExcuseLabel(rackid, type, value){
	    	$.ajax({
	            type:"POST",
	            url :"/reparo/racks/saveooslaexcuselabel",
	            data: JSON.stringify({'type':type,'label':value,'rackid':rackid}),
	            contentType: "application/json",
	            beforeSend:function(){
	               
	            },
	            success:function(data){
	            	if(data.status.statusCode == 200) {
	                	
	                }else{
	                	alert('excuse label change save failed on rack '+rackid);              	
	                } 
	            },
	            complete: function(XMLHttpRequest, textStatus){
	                
	            },
	            error: function(){
	                
	            }
	         });	    	
        	
        }
        
	    function changestatus(i, content){        	   
     	   if(document.getElementById('image'+i).src.indexOf('up.png')>0){
     		   var row = document.getElementById('target'+i).parentNode.parentNode;
     		   row.parentNode.removeChild(row);     		   
     		   document.getElementById('image'+i).src='/img/<%=PaasContext.getBuildId()%>/down.png';
     	   }else if(document.getElementById('image'+i).src.indexOf('down.png')>0){        		           		   
     		   document.getElementById('target'+i).style.display = "inline-block";
     		   randor(i,content);
     		   document.getElementById('image'+i).src='/img/<%=PaasContext.getBuildId()%>/up.png';        		   
     	   }
        }
	    
	    function changestatus2(i, content){ 
	     	   if(document.getElementById('target'+i).style.display=="inline-block" && document.getElementById('target'+i).innerHTML.indexOf('<table')>-1){
	     		   var row = document.getElementById('target'+i).parentNode.parentNode;
	     		   row.parentNode.removeChild(row); 	 
	     		   document.getElementById('image'+i).src='/img/<%=PaasContext.getBuildId()%>/down.png';
	     	   }else {	     		   
	     		   document.getElementById('target'+i).style.display = "inline-block";	     		  
	     		   randor2(i,content);	     		           		  
	     	   }
	        }
	    
	    function randor2(i, content){	    	
	    	var obj = eval(content);
			var content ='<html><body><table class="table table-bordered table-condensed" style="background-color: #D8F0DA"><tr><th>Ticket Type</th><th>Ticket ID</th><th>Status</th><th>Open Time</th><th>Last Update Time</th><th>Duration</th></tr>';
			var id = obj["rqsvr_id"];
			
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>RQSVR</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["rqsvr_id"]+'">'+obj["rqsvr_id"]+'</a></td><td>'+obj["rqsvr_status"]+'</td><td>'+obj["rqsvr_open_time"]+'</td><td>'+obj["rqsvr_lastupdate_time"]+'</td><td>'+obj["rqsvr_duration"]+'</td></tr>';				
			}
			var id = obj["lgsrv_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>LGSRV</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["lgsrv_id"]+'">'+obj["lgsrv_id"]+'</a></td><td>'+obj["lgsrv_status"]+'</td><td>'+obj["lgsrv_open_time"]+'</td><td>'+obj["lgsrv_lastupdate_time"]+'</td><td>'+obj["lgsrv_duration"]+'</td></tr>';				
			}			
			var id = obj["swpfa_mgmt_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>SWPFA(mgmt)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["swpfa_mgmt_id"]+'">'+obj["swpfa_mgmt_id"]+'</a></td><td>'+obj["swpfa_mgmt_status"]+'</td><td>'+obj["swpfa_mgmt_open_time"]+'</td><td>'+obj["swpfa_mgmt_lastupdate_time"]+'</td><td>'+obj["swpfa_mgmt_duration"]+'</td></tr>';				
			}
			var id = obj["swpfa_traffic_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>SWPFA(traffic)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["swpfa_traffic_id"]+'">'+obj["swpfa_traffic_id"]+'</a></td><td>'+obj["swpfa_traffic_status"]+'</td><td>'+obj["swpfa_traffic_open_time"]+'</td><td>'+obj["swpfa_traffic_lastupdate_time"]+'</td><td>'+obj["swpfa_traffic_duration"]+'</td></tr>';				
			}
			var id = obj["site_mgmt_precabling_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Site Precabling(mgmt)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["site_mgmt_precabling_id"]+'">'+obj["site_mgmt_precabling_id"]+'</a></td><td>'+obj["site_mgmt_precabling_status"]+'</td><td>'+obj["site_mgmt_precabling_open_time"]+'</td><td>'+obj["site_mgmt_precabling_lastupdate_time"]+'</td><td>'+obj["site_mgmt_precabling_duration"]+'</td></tr>';				
			}
			var id = obj["site_traffic_precabling_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Site Precabling(traffic)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["site_traffic_precabling_id"]+'">'+obj["site_traffic_precabling_id"]+'</a></td><td>'+obj["site_traffic_precabling_status"]+'</td><td>'+obj["site_traffic_precabling_open_time"]+'</td><td>'+obj["site_traffic_precabling_lastupdate_time"]+'</td><td>'+obj["site_traffic_precabling_duration"]+'</td></tr>';				
			}
			var id = obj["network_mgmt_pre_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Network Preconfig(mgmt)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["network_mgmt_pre_id"]+'">'+obj["network_mgmt_pre_id"]+'</a></td><td>'+obj["network_mgmt_pre_status"]+'</td><td>'+obj["network_mgmt_pre_open_time"]+'</td><td>'+obj["network_mgmt_pre_lastupdate_time"]+'</td><td>'+obj["network_mgmt_pre_duration"]+'</td></tr>';				
			}
			var id = obj["network_traffic_pre_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Network Preconfig(traffic)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["network_traffic_pre_id"]+'">'+obj["network_traffic_pre_id"]+'</a></td><td>'+obj["network_traffic_pre_status"]+'</td><td>'+obj["network_traffic_pre_open_time"]+'</td><td>'+obj["network_traffic_pre_lastupdate_time"]+'</td><td>'+obj["network_traffic_pre_duration"]+'</td></tr>';				
			}
			var id = obj["site_receive_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Site Receive</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["site_receive_id"]+'">'+obj["site_receive_id"]+'</a></td><td>'+obj["site_receive_status"]+'</td><td>'+obj["site_receive_open_time"]+'</td><td>'+obj["site_receive_lastupdate_time"]+'</td><td>'+obj["site_receive_duration"]+'</td></tr>';				
			}
			var id = obj["site_mgmt_scanmoveinstall_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Site ScanMoveInstall(mgmt)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["site_mgmt_scanmoveinstall_id"]+'">'+obj["site_mgmt_scanmoveinstall_id"]+'</a></td><td>'+obj["site_mgmt_scanmoveinstall_status"]+'</td><td>'+obj["site_mgmt_scanmoveinstall_open_time"]+'</td><td>'+obj["site_mgmt_scanmoveinstall_lastupdate_time"]+'</td><td>'+obj["site_mgmt_scanmoveinstall_duration"]+'</td></tr>';				
			}
			var id = obj["site_traffic_scanmoveinstall_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Site ScanMoveInstall(traffic)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["site_traffic_scanmoveinstall_id"]+'">'+obj["site_traffic_scanmoveinstall_id"]+'</a></td><td>'+obj["site_traffic_scanmoveinstall_status"]+'</td><td>'+obj["site_traffic_scanmoveinstall_open_time"]+'</td><td>'+obj["site_traffic_scanmoveinstall_lastupdate_time"]+'</td><td>'+obj["site_traffic_scanmoveinstall_duration"]+'</td></tr>';				
			}
			var id = obj["site_planvsinstall_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Site PlanVsInstall</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["site_planvsinstall_id"]+'">'+obj["site_planvsinstall_id"]+'</a></td><td>'+obj["site_planvsinstall_status"]+'</td><td>'+obj["site_planvsinstall_open_time"]+'</td><td>'+obj["site_planvsinstall_lastupdate_time"]+'</td><td>'+obj["site_planvsinstall_duration"]+'</td></tr>';				
			}
			var id = obj["network_mgmt_post_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Network ConfigTor(mgmt)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["network_mgmt_post_id"]+'">'+obj["network_mgmt_post_id"]+'</a></td><td>'+obj["network_mgmt_post_status"]+'</td><td>'+obj["network_mgmt_post_open_time"]+'</td><td>'+obj["network_mgmt_post_lastupdate_time"]+'</td><td>'+obj["network_mgmt_post_duration"]+'</td></tr>';				
			}
			var id = obj["network_traffic_post_id"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>Network ConfigTor(traffic)</td><td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid='+obj["network_traffic_post_id"]+'">'+obj["network_traffic_post_id"]+'</a></td><td>'+obj["network_traffic_post_status"]+'</td><td>'+obj["network_traffic_post_open_time"]+'</td><td>'+obj["network_traffic_post_lastupdate_time"]+'</td><td>'+obj["network_traffic_post_duration"]+'</td></tr>';				
			}
			var id = obj["configtor_mgmt_job_count"];
			if(id!=null && id>0){				
				content+='<tr><td>'+obj["configtor_mgmt_job_count"]+' ConfigTor Jobs(mgmt)</td><td><a href="/reparo/jobs/'+obj["rack_id"]+'">job detail</a></td><td>'+obj["configtor_mgmt_job_success_rate"]*100+'% succeed</td><td>'+obj["configtor_mgmt_job_first_start_time"]+'</td><td>'+obj["configtor_mgmt_job_last_start_time"]+'</td><td>'+obj["configtor_mgmt_job_duration"]+'</td></tr>';				
			}
			var id = obj["configtor_traffic_job_count"];
			if(id!=null && id>0){				
				content+='<tr><td>'+obj["configtor_traffic_job_count"]+' ConfigTor Jobs(traffic)</td><td><a href="/reparo/jobs/'+obj["rack_id"]+'">job detail</a></td><td>'+obj["configtor_traffic_job_success_rate"]*100+'% succeed</td><td>'+obj["configtor_traffic_job_first_start_time"]+'</td><td>'+obj["configtor_traffic_job_last_start_time"]+'</td><td>'+obj["configtor_traffic_job_duration"]+'</td></tr>';				
			}
			var id = obj["validaterack_job_count"];
			if(id!=null && id>0){				
				content+='<tr><td>'+obj["validaterack_job_count"]+' ValidateRack Jobs</td><td><a href="/reparo/jobs/'+obj["rack_id"]+'">job detail</a></td><td>'+obj["validaterack_job_success_rate"]*100+'% succeed</td><td>'+obj["validaterack_job_first_start_time"]+'</td><td>'+obj["validaterack_job_last_start_time"]+'</td><td>'+obj["validaterack_job_duration"]+'</td></tr>';				
			}
			var id = obj["bootstrap_job_count"];
			if(id!=null && id>0){				
				content+='<tr><td>'+obj["bootstrap_job_count"]+' Bootstrap Jobs</td><td><a href="/reparo/jobs/'+obj["rack_id"]+'">job detail</a></td><td>'+obj["bootstrap_job_success_rate"]*100+'% succeed</td><td>'+obj["bootstrap_job_first_start_time"]+'</td><td>'+obj["bootstrap_job_last_start_time"]+'</td><td>'+obj["bootstrap_job_duration"]+'</td></tr>';				
			}
			var id = obj["sasrv_id_list"];
			if(id!=null && id!='null' && !(id==='') && id!='[object Object]'){				
				content+='<tr><td>SASRV</td><td>'+obj["sasrv_id_list"]+'</td><td>'+obj["sasrv_status_list"]+'</td><td>'+obj["sasrv_start_time"]+'</td><td>'+obj["sasrv_lastupdate_time"]+'</td><td>'+obj["sasrv_duration"]+'</td></tr>';				
			}
			content+='</table></body></html>';			
			document.getElementById("target"+i).innerHTML+=content;			
   		}
	    
	    function randor(i, content){
	    	var obj = eval(content);
			var events = [];
			var total_start = new Date();
			var total_end = new Date();
			
			var open_date = obj["rqsvr_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);				
				var end = new Date(start.getTime() + obj["rqsvr_duration"]*24*60*60*1000);				
				
				total_start = new Date(start.getTime() - 10*24*60*60*1000);
				total_end = new Date(end.getTime() + 10*24*60*60*1000);
				events.push({dates: [start, end], title: obj["rqsvr_id"]+"("+obj["rqsvr_status"]+") [opened on "+obj["rqsvr_open_time"]+", duration "+obj["rqsvr_duration"]+" days]", section: 0, attrs: {fill: "#44d9e6",stroke: "#44d9e6"}})
			}
			
			open_date = obj["lgsrv_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);	
				if(start.getTime() > total_start.getTime()){
					var end = new Date(start.getTime() + obj["lgsrv_duration"]*24*60*60*1000);					

			
					events.push({dates: [start, end], title: obj["lgsrv_id"]+"("+obj["lgsrv_status"]+") [opened on "+obj["lgsrv_open_time"]+", duration "+obj["lgsrv_duration"]+" days]", section: 0})	
				}				
			}
			var receivediff = 0;
			open_date = obj["site_receive_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
					var end = new Date(start.getTime() + obj["site_receive_duration"]*24*60*60*1000);
					if(obj["site_receive_status"]!=null && (obj["site_receive_status"]=='Closed' || obj["site_receive_status"]=='Resolved')){
						var receivedate = end;
						var now = new Date(Date.now());
						receivediff = (receivedate.getTime() - now.getTime());
					}
					events.push({dates: [start, end], title: "site receive "+obj["site_receive_id"]+"("+obj["site_receive_status"]+") [opened on "+obj["site_receive_open_time"]+", duration "+obj["site_receive_duration"]+" days]", section: 0, attrs: {fill: "black", stroke: "black"}})
				}
			}else if(obj["lgsrv_status"]!=null && (obj["lgsrv_status"]=='Closed' || obj["lgsrv_status"]=='Resolved')){
				open_date = obj["lgsrv_open_time"];
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				var end = new Date(start.getTime() + obj["lgsrv_duration"]*24*60*60*1000);				
				var receivedate = end;
				var now = new Date(Date.now());
				receivediff = (receivedate.getTime() - now.getTime());
			}
		   
		   open_date = obj["site_planvsinstall_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);	
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["site_planvsinstall_duration"]*24*60*60*1000);				

				
				events.push({dates: [start, end], title: "site planvsinstall "+obj["site_planvsinstall_id"]+"("+obj["site_planvsinstall_status"]+") [opened on "+obj["site_planvsinstall_open_time"]+", duration "+obj["site_planvsinstall_duration"]+" days]", section: 0, attrs: {fill: "#ccac00", stroke:"#ccac00"}})
				}
			}
    
		    open_date = obj["validaterack_job_first_start_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["validaterack_job_duration"]*24*60*60*1000);				

				
				events.push({dates: [start, end], title: "reparo rackvalidation "+obj["validaterack_job_count"]+" jobs("+obj["validaterack_job_success_rate"]*100+"% success) [started on "+obj["validaterack_job_first_start_time"]+", duration "+obj["validaterack_job_duration"]+" days]", section: 0, attrs: {fill: "pink", stroke:"pink"}})
				}
			}
			
			open_date = obj["sasrv_start_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);				
				var end = new Date(start.getTime() + obj["sasrv_duration"]*24*60*60*1000);						

		
				events.push({dates: [start, end], title: obj["sasrv_id_list"]+" [started on "+obj["sasrv_start_time"]+", duration "+obj["sasrv_duration"]+" days]", section: 0, attrs: {fill: "#8b9dc3", stroke:"#8b9dc3"}})
			}
	
			open_date = obj["bootstrap_job_first_start_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["bootstrap_job_duration"]*24*60*60*1000);					

			
				events.push({dates: [start, end], title: "reparo bootstrap "+obj["bootstrap_job_count"]+" jobs("+obj["bootstrap_job_success_rate"]*100+"% success) [started on "+obj["bootstrap_job_first_start_time"]+", duration "+obj["bootstrap_job_duration"]+" days]", section: 0, attrs: {fill: "white", stroke:"white"}})
				}
			}
			
			open_date = obj["swpfa_traffic_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["swpfa_traffic_duration"]*24*60*60*1000);					

			
				events.push({dates: [start, end], title: "swpfa for traffic switch "+obj["swpfa_traffic_id"]+"("+obj["swpfa_traffic_status"]+") [opened on "+obj["swpfa_traffic_open_time"]+", duration "+obj["swpfa_traffic_duration"]+" days]", section: 0, attrs: {fill: "#a0522d", stroke:"#a0522d"}})
				}
			}
			open_date = obj["site_traffic_precabling_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["site_traffic_precabling_duration"]*24*60*60*1000);			

					
				events.push({dates: [start, end], title: "site precabling for traffic switch "+obj["site_traffic_precabling_id"]+"("+obj["site_traffic_precabling_status"]+") [opened on "+obj["site_traffic_precabling_open_time"]+", duration "+obj["site_traffic_precabling_duration"]+" days]", section: 0, attrs: {fill: "red", stroke:"red"}})
				}
			}
			open_date = obj["network_traffic_pre_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["network_traffic_pre_duration"]*24*60*60*1000);				

				
				events.push({dates: [start, end], title: "network preconfig for traffic switch "+obj["network_traffic_pre_id"]+"("+obj["network_traffic_pre_status"]+") [opened on "+obj["network_traffic_pre_open_time"]+", duration "+obj["network_traffic_pre_duration"]+" days]", section: 0, attrs: {fill: "orange", stroke:"orange"}})
				}
			}
			open_date = obj["site_traffic_scanmoveinstall_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["site_traffic_scanmoveinstall_duration"]*24*60*60*1000);			

					
				events.push({dates: [start, end], title: "site scanmoveinstall for traffic switch "+obj["site_traffic_scanmoveinstall_id"]+"("+obj["site_traffic_scanmoveinstall_status"]+") [opened on "+obj["site_traffic_scanmoveinstall_open_time"]+", duration "+obj["site_traffic_scanmoveinstall_duration"]+" days]", section: 0, attrs: {fill: "#ffdb00", stroke:"#ffdb00"}})
				}
			}
			
			open_date = obj["configtor_traffic_job_first_start_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["configtor_traffic_job_duration"]*24*60*60*1000);				

				
				events.push({dates: [start, end], title: "configTor job for traffic switch "+obj["configtor_traffic_job_count"]+" jobs("+obj["configtor_traffic_job_success_rate"]*100+"% success) [started on "+obj["configtor_traffic_job_first_start_time"]+", duration "+obj["configtor_traffic_job_duration"]+" days]", section: 0, attrs: {fill: "purple", stroke:"purple"}})
				}
			}
			
			
			
			open_date = obj["swpfa_mgmt_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["swpfa_mgmt_duration"]*24*60*60*1000);					

			
				events.push({dates: [start, end], title: "swpfa for mgmt switch "+obj["swpfa_mgmt_id"]+"("+obj["swpfa_mgmt_status"]+") [opened on "+obj["swpfa_mgmt_open_time"]+", duration "+obj["swpfa_mgmt_duration"]+" days]", section: 0, attrs: {fill: "#a0522d", stroke:"#a0522d"}})
				}
			}
			open_date = obj["site_mgmt_precabling_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["site_mgmt_precabling_duration"]*24*60*60*1000);				

				
				events.push({dates: [start, end], title: "site precabling for mgmt switch "+obj["site_mgmt_precabling_id"]+"("+obj["site_mgmt_precabling_status"]+") [opened on "+obj["site_mgmt_precabling_open_time"]+", duration "+obj["site_mgmt_precabling_duration"]+" days]", section: 0, attrs: {fill:  "red", stroke:"red"}})
				}
			}
			open_date = obj["network_mgmt_pre_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["network_mgmt_pre_duration"]*24*60*60*1000);				

				
				events.push({dates: [start, end], title: "network preconfig for mgmt switch "+obj["network_mgmt_pre_id"]+"("+obj["network_mgmt_pre_status"]+") [opened on "+obj["network_mgmt_pre_open_time"]+", duration "+obj["network_mgmt_pre_duration"]+" days]", section: 0, attrs: {fill: "orange", stroke:"orange"}})
				}
			}
			open_date = obj["site_mgmt_scanmoveinstall_open_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["site_mgmt_scanmoveinstall_duration"]*24*60*60*1000);			

					
				events.push({dates: [start, end], title: "site scanmoveinstall for mgmt switch "+obj["site_mgmt_scanmoveinstall_id"]+"("+obj["site_mgmt_scanmoveinstall_status"]+") [opened on "+obj["site_mgmt_scanmoveinstall_open_time"]+", duration "+obj["site_mgmt_scanmoveinstall_duration"]+" days]", section: 0, attrs: {fill: "#ffdb00", stroke:"#ffdb00"}})
				}
			}
			
			open_date = obj["configtor_mgmt_job_first_start_time"];
			if(open_date!=null && open_date!='null'){
				open_date = open_date.substring(0,10);
				var start = new Date(open_date);
				if(start.getTime() > total_start.getTime()){
				var end = new Date(start.getTime() + obj["configtor_mgmt_job_duration"]*24*60*60*1000);				

				
				events.push({dates: [start, end], title: "configTor job for mgmt switch "+obj["configtor_mgmt_job_count"]+" jobs("+obj["configtor_mgmt_job_success_rate"]*100+"% success) [started on "+obj["configtor_mgmt_job_first_start_time"]+", duration "+obj["configtor_mgmt_job_duration"]+" days]", section: 0, attrs: {fill: "purple", stroke:"purple"}})
				}
			}
			
			
			
		
		   var sections = [
		   {dates: [total_start, total_end], title: obj["rack_id"]+" on boarding process", section: 0, attrs: {fill: "#a4e312"}},
		   
		   ];
		
		   var timeline1 = new Chronoline(document.getElementById("target"+i), events,
				     {visibleSpan: total_end.getTime() - total_start.getTime(),
						animated: false,		 
				      tooltips: true,
				      markTodayDiff: receivediff,
						labelInterval: isHalfMonth,
				      defaultStartDate: total_start,
				      sections: sections,
				      sectionLabelAttrs: {'fill': '#997e3d', 'font-weight': 'bold'},				      
				   });

   }
    </script>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter({
	theme: 'blue', 
	<%if(!reportmode){%>sortList: [[3,1]],<%}else{%>sortList: [[5,1]],<%}%> 	
    headers: {
    	7: { sorter: 'digit'},
    	8: { sorter: 'digit'},
    	9: { sorter: 'digit'},
        12: { sorter: 'digit'},
        14: { sorter: 'digit'}
    }
    
  });

</script>
<%@include file="../apifooter.jsp"%>

