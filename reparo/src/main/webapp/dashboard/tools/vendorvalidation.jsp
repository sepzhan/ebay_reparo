<%@page import="java.util.Map" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.multisku.SKUHelper" %>
<%@page import="com.ebay.cloud.reparo.index.SearchIndex" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>

<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>


<html><head><title>Reparo Dashboard</title>
    <meta name="author" content="Tod Sambar" />
    <meta http-equiv="content-type" content="text/html; charset=UTF-8">
    <link rel="shortcut icon" href="/img/<%=PaasContext.getBuildId()%>/favicon.ico" type="image/vnd.microsoft.icon" />
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap-responsive.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/reparo.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquerysteps.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/font-awesome-4.5.0/css/font-awesome.min.css"/>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/tooltipster.css" />    
    <script src="/js/<%=PaasContext.getBuildId()%>/jquery-3.6.0.min.js"></script>
	<script src="/js/<%=PaasContext.getBuildId()%>/jquery-migrate-3.3.2.min.js"></script>
    <link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquery-ui.css"/>
    <script src="/js/<%=PaasContext.getBuildId()%>/bootstrap.min.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/highcharts-6.0.7.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/knob.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/nav.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/position.js"></script>
    <script src="/js/<%=PaasContext.getBuildId()%>/jquery.tooltipster.min.js"></script>
</head>

<script type="text/javascript">	
    function validateForm() {
    	if($('#assets').val() == '') {
			alert('Please enter one or more assets');
			return false;
		}    	    
		if ($('#jobname').val() == "-1") {
			alert("Please select a job option.");
			return false;
		}		
		return true;
	}   
    const newUrl = `${window.location.origin}/dashboard/tools/vendorvalidation.jsp`;
    history.replaceState(null, '', newUrl);
</script>



<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Vendor Validation Portal
        </div>    
        <div class="box-table"><div class="content-inner">        
        
        <form method="POST" action="/reparo/tools/executejobinbulk" onsubmit="return validateForm();">
        <table>        
        <tr id="assettext1"><td colspan="8">Please provide Asset IDs as input. This tool kicks off the validation Job on all the assets entered.
        </td></tr>
        <tr id="assettext2"><td><b>Assets </b></td><td colspan="7">
            <textarea name="AssetIDs" id="assets" class="span10" rows="15" placeholder="ASSET00999999,ASSET00999998" style="width: 500px;"></textarea>
		</td></tr>
        <tr valign=top><td><b>Action</b></td><td colspan="7">
            <select id="jobname" name="job">
            	<option value="-1">--select one--</option>			
                <option value="fixassetnochangevendor">Run Validation</option>            
                <option value="checkresultvendor">Check Validation Result</option>            
            </select>
            </td></tr>        
        </table>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        
        
        </div></div>

<%    
	EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
	EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());

    if (it != null) {
        int status = it.getStatus().getStatusCode();
        String statusMsg = it.getStatus().getMessage();
        if (statusMsg == null) {
            statusMsg = "";
        }
%>
        <hr>
        <div class="alert <%= (status == 200 ? "alert-success" : "alert-error") %>" style="margin-top: 10px;">
            <b>Status:</b> <%=status%>
            <% if (statusMsg != null && statusMsg.length() > 0) { %>
                &nbsp;&nbsp;<b>Message:</b> <%=statusMsg%>
            <% } %>
        </div>
<%
    }

    if (it!=null && result != null) {
    int status = it.getStatus().getStatusCode();
    if(status == 200 || (result != null && result.getTotalNum() > 0)){ %>
		<hr>		
		<table border=1 cellpadding=2>			
				<tr>
					<th> Asset </th>			
					<th> Result </th>			
				</tr>
            <% for (Entity job : result.getResult()) {
                String jobId = job == null ? null : job.get("jobid");
                String jobResultMsg = job == null ? null : job.get("result");
                boolean validReparoJobId = Validator.isReparoJob(jobId);
                String displayMsg = StringUtils.isBlank(jobResultMsg)
                    ? "asset has a running job currently, please retry later"
                    : jobResultMsg;
            %>
                <tr><td><%=job.getName()%></td>					
                    <td>
                        <% if (validReparoJobId) { %>
                            <a href="/reparo/jobs/vendordetails/<%=jobId%>?output=jsp&isCheckSummary=on"><%=jobResultMsg%></a>
                        <% } else { %>
                            <%=displayMsg%>
                        <% } %>
                    </td>								
                </tr>
            <% } %>
		</table>
    <%}%>	
<%	} %>

    </div>
</div>
