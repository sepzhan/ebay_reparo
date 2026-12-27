<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No assets associated with the rack.
<% } else {
    int onprobation = result.countEntities("healthstatus", "OnProbation");
    boolean supportedaz = Validator.supportedAvailabilityZone(it.getLabel(),
    		StateServer.getInstance().getAllAvailabilityZones());
%>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Servers</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Used</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'used', ['State']);"><h4><%=result.countEntities("state", "used")%></h4></div></td>
    <td style="text-align:center"><b>Free</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'free', ['State']);"><h4><%=result.countEntities("state", "free")%></h4></div></td>
    <td style="text-align:center"><b>Healthy</b><br/><div class="btn btn-small btn-success" onclick="$.uiTableFilter($('#dTable'), 'Healthy', ['Health']);"><h4><%=result.countEntities("healthstatus", "Healthy")%></h4></div></td>
    <% if (onprobation > 0) { %>
        <td style="text-align:center"><b>Probation</b><br/><div class="btn btn-small btn-info" onclick="$.uiTableFilter($('#dTable'), 'OnProbation', ['Health']);"><h4><%=onprobation%></h4></div></td>
    <% } %>
    <td style="text-align:center"><b>Bootstrapped</b><br/><div class="btn btn-small btn-info" onclick="$.uiTableFilter($('#dTable'), 'faultdomain', ['Fault Domain']);"><h4><%=result.countContains(StateConstants.FAULTDOMAIN)%></h4></div></td>
    <td style="text-align:center"><b>Maintenance</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#dTable'), 'Maintenance', ['Health']);"><h4><%=result.countEntities("healthstatus", "Maintenance")%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-small btn-warning" onclick="$.uiTableFilter($('#dTable'), 'ticket', ['Asset']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th></th><th>Asset</th><th>Mfg</th><th>RU</th><th>Serial</th><th>Tag</th>
        <th>Resource</th><th>Account</th><th>Type</th><th>State</th>
        <th>Fault Domain</th><th>Health</th>
        <!-- <th>Port &nbsp;<a class="rack-port-status-checking hidden" href="javascript:{}" onclick=""><i class="fa fa-dashboard"></i></a></th>  -->
        <th>Lom Pingable</th>
        <th>Power Status</th>
        <th>Server Pingable</th>
        
        </tr></thead><tbody>
    <%
    int row = 0;
    for (Entity entity : result.getResult()) {
        row++;
        if (entity.contains("ticket")) {
            pageContext.setAttribute("ticket", entity.get("ticket"));
        }
        String compute = (entity.contains(StateConstants.COMPUTETYPE) && 
            !StateConstants.COMPUTETYPE_UNKNOWN.equals(entity.get(StateConstants.COMPUTETYPE)) &&
            !"none".equalsIgnoreCase(entity.get(StateConstants.COMPUTETYPE))) ?
            entity.get(StateConstants.COMPUTETYPE) : 
            entity.get(StateConstants.SERVERTYPE);
    %>
        <tr class="asset-info-container-row-<%=entity.getName()%>" valign=top><td><%=row%></td><td nowrap>
            <a href="/reparo/assets/<%=ServletUtils.urlEncode(it.getId())%>/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a> &nbsp;
            <% if (supportedaz) { %>
                <span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=ServletUtils.urlEncode(entity.get("rackid"))%>/<%=ServletUtils.urlEncode(entity.getName())%>"><i class="icon-eye-open"></i></a></span>
            <% } %>
        <% if (entity.contains("ticket")) { %>
            <span style="display:none">ticket</span>
            <%@include file="helpers/ticket.jsp"%> <% } %>
        <% if (entity.contains("fault")) { %>
            <a href="#" id="<%=entity.getName()%>" rel="popover" data-placement="bottom" data-content="<%=entity.get("fault")%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
        <% } %>
        </td>
        <td><%=entity.get(StateConstants.MANUFACTURER)%></td>
        <td><%=entity.get(StateConstants.RACKUNITNO)%></td>
        <td><%=entity.get(StateConstants.SERIAL)%></td>
        <td><%=entity.get(StateConstants.TAG)%></td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.RESERVED_RESOURCE))%></td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.ACCOUNT_LABEL))%></td>
        <td>

                <%=compute%>

        </td>
        <td><%=entity.get(StateConstants.STATE)%></td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.FAULTDOMAIN))%></td>
            <% if (entity.contains(StateConstants.FAULTDOMAIN)) { %>
            <span style="display:none">faultdomain</span>
            <% } %>
        <td>
            <% if ("Healthy".equalsIgnoreCase(entity.get("healthstatus"))) { %>
                <span class="alert-success">Healthy</span>
            <% } else if (StringUtils.isBlank(entity.get("healthstatus"))) { %>
                <span class="alert-info">Unknown</span>
            <% } else if ("OnProbation".equalsIgnoreCase(entity.get("healthstatus"))) { %>
                <span class="alert-info">OnProbation</span>
            <% } else if ("Maintenance".equalsIgnoreCase(entity.get("healthstatus"))) { %>
                <span class="alert-error">Maintenance</span>
            <% } else { %>
                <span class="alert-error"><%=entity.get("healthstatus")%></span>
            <% } %>
        </td>
        <!-- 
        <td>
         <div class="<%=entity.getName()%>-port-status-div"><a class="<%=entity.getName()%>-port-status-link" href="javascript:{}" onclick="checkPortStatusDetail('<%=entity.getName()%>-port-status-detials-container-row','asset-info-container-row-<%=entity.getName()%>')"><span class="<%=entity.getName()%>-port-status-val1"></span></a></div>
         <i class="icon-refresh port-status-icon-refresh" style="margin-right:2px;opacity:0.5;filter: alpha(opacity=50);"></i>
        </td>
         -->
        <td>
         <div class="<%=entity.getName()%>-lomping-status-div"></div>
         <i class="icon-refresh lomping-status-icon-refresh" style="margin-right:2px;opacity:0.5;filter: alpha(opacity=50);"></i>         
        </td>
        <td>
         <div class="<%=entity.getName()%>-power-status-div"></div>
         <i class="icon-refresh power-status-icon-refresh" style="margin-right:2px;opacity:0.5;filter: alpha(opacity=50);"></i>         
        </td>
        <td>
         <div class="<%=entity.getName()%>-serverping-status-div"></div>
         <i class="icon-refresh serverping-status-icon-refresh" style="margin-right:2px;opacity:0.5;filter: alpha(opacity=50);"></i>         
        </td>
        
        </tr>
        
    <% } %>
    </tbody></table>
    <table>
     <% for (Entity entity : result.getResult()) {%>
    <tr class="port-status-detials-container-row <%=entity.getName()%>-port-status-detials-container-row hidden"><td colspan="14">
        	<div class="<%=entity.getName()%>-port-status-detials-container">
               	<span style="float:right">
 					<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closePortStatus('<%=entity.getName()%>-port-status-detials-container-row')">&times;</button>
				</span>
              	<div class="<%=entity.getName()%>-port-status-detials-div"></div>
             </div>
        </td></tr>
    <% } %>
    </table>
    <textarea rows="10" style="width:97%" class="hidden form-control portStatusResult" id="portStatusResult" name="portStatusResult" placeholder="Port Status Result" autocomplete="off"></textarea>
<% } %>
</div>
<script type="text/javascript">
    $.tablesorter.addWidget({
        id: "indexCol",
        // format is called when the on init and when a sorting has finished
        format: function(table) {
        	$(".asset-info-port-info").remove();

            // loop all tr elements and set the value for the first column
            for(var i=0; i <= table.tBodies[0].rows.length; i++) {
                $("tbody tr:eq(" + (i - 1) + ") td:first",table).html(i);
            }
	        console.log("sorted");
        }
    });
    
    $("#dTable").tablesorter({sortList: [[3,0]], widgets: ['indexCol'], headers: { 9: { sorter: "text" } } } );
    
    $("[rel=tooltip]").tooltipster({contentAsHTML: true});
    
    $(function() {
		try {
			//checkRackPortStatus('<%=ServletUtils.urlEncode(it.getId())%>');
			checkRackServerPowerStatus('<%=ServletUtils.urlEncode(it.getId())%>');
            checkRackLomPingStatus('<%=ServletUtils.urlEncode(it.getId())%>');
            checkRackServerPingStatus('<%=ServletUtils.urlEncode(it.getId())%>');
		} catch (e) {
			console.log(e)
		}
	});

    function checkAssetsPowerStatus(){
        var powerTds = $(".power_status");
        var assetTdIdPrefix = "td_power_";
        var assetids = [];
        var supportedAssets = [];
        var notSupportedAssets = [];
        for(var i=0;i<powerTds.length;i++){
            var assetid = powerTds[i].id;
            assetid = assetid.substr(assetTdIdPrefix.length,assetid.length);
            assetids.push(assetid);
        }
        $.ajax({
            url:"/reparo/v2/utilization/power/search",
            data: JSON.stringify(assetids),
            contentType:"application/json",
            type: 'POST',
            dataType : 'JSON',
            cache : false,
            success:function(data){
                if(data.length>0){
                    for(var i=0;i<data.length;i++){
                        var powerData = data[i];
                        var powerValue;
                        var assetid = powerData.deviceId;
                        if(powerData.status=="OK"){
                            powerValue = powerData.value+" watts";
                            if(powerData.comments.length>0){
                                powerValue += " ("+powerData.comments+")"
                            }
                        }else if(powerData.status=="NOT SUPPORTED"){
                            powerValue="Not Supported";
                        }else{
                            powerValue="N/A";
                        }
                        supportedAssets.push(assetid);
                        $('#'+assetTdIdPrefix+assetid).html(powerValue);
                    }
                }
                notSupportedAssets = assetids.filter(function(el){
                                        return supportedAssets.indexOf(el)<0;
                                        });
                for(i=0;i<notSupportedAssets.length;i++){
                    check_if_is_candidate(notSupportedAssets[i]);
                }

            },
            error:function(){
                ;
            }
        });

    }

    function check_if_is_candidate(assetid){
        $.ajax({
            url:"/reparo/v2/utilization/assetCandidateState/"+assetid,
            contentType:"application/json",
            type: 'GET',
            dataType : 'JSON',
            cache : false,
            success:function(data){
                if(data.hasOwnProperty("POWER_READING_SHARK")){
                    if(!data.POWER_READING_SHARK){
                        // has no power data
                        var button = document.createElement("input");
                        button.type="button";
                        button.value="Enable Power Reading";
                        button.onclick=add_to_power_reading;
                        $('#td_power_'+assetid).html('');
                        $('#td_power_'+assetid).append('<button type=\"button\" class=\"btn btn-link\" onclick="add_to_power_reading(\''+assetid+'\')">Enable Power Reading</button>');
                    }
                }
            },
            error:function(){

            }
        });
    }

    function add_to_power_reading(assetid){
        $.ajax({
            url:"/reparo/v2/utilization/power/assets",
            data:'["'+assetid+'"]',
            contentType:"application/json",
            type: 'PUT',
            dataType : 'JSON',
            cache : false,
            success:function(){
                $('#td_power_'+assetid).html("Added");
            },
            error:function(){
                $('#td_power_'+assetid).html('<button type=\"button\" class=\"btn btn-link\" onclick="add_to_power_reading(\''+assetid+'\')">Retry</button>');
            }
        });
    }

    
    function checkRackPortStatus(rackId) {
		$.ajax({
		    type:"GET",
		    url :"/reparo/assets/" + rackId+"/portstatus",
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status.statusCode == 200) {
		    		for(index in data.result.result) {
		    			// console.log(data.result.result[index]);
		    			var portStatusInfo = data.result.result[index];
		    			var assetId = portStatusInfo._name;
		    			var AdminStatus = portStatusInfo.AdminStatus;
		    			var LinkStatus = portStatusInfo.LinkStatus;
		    			var details = portStatusInfo.details;
		    			details['SwitchName'] = portStatusInfo.switchName;
		    			$("."+assetId+"-port-status-val1").html("<span class='"+ (AdminStatus != 'up'?"alert-error":"alert-success")+"'>"+AdminStatus+"</span>&nbsp;/&nbsp;" + 
		    													"<span class='"+ (LinkStatus != 'up'?"alert-error":"alert-success")+"'>"+ LinkStatus+"</span>");
		    			$("."+assetId+"-port-status-detials-div").html(syntaxJson(syntaxJsonString(details)));
		    		}
		    		$("#portStatusResult").val(JSON.stringify(data));
		    		$(".rack-port-status-checking").removeClass("hidden");
			        $(".rack-port-status-checking").show();
		    		
		    		$(".rack-port-status-checking")
					.off()
					.click(
						function() {
							checkRackPortStatusDashboard('<%=it.getId()%>')
						});
		    		
		    	} else {
		    		handleError(data.status.message);
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	$(".port-status-icon-refresh").addClass("hidden");
    	        $(".port-status-icon-refresh").hide();
		    },
		    error: function(){
		    	handleError("Faild to check port status, please retry later.");
		    }
		 });
	}
    
    
    function checkRackLomPingStatus(rackId) {
		$.ajax({
		    type:"GET",
		    url :"/reparo/assets/" + rackId+"/lompingstatus",
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status.statusCode == 200) {
		    		for(index in data.result.result) {
		    			// console.log(data.result.result[index]);
		    			var lomPingStatusInfo = data.result.result[index];
		    			var assetId = lomPingStatusInfo._name;
		    			var lomPingStatus = lomPingStatusInfo.lompingstatus;
		    			
		    			$("."+assetId+"-lomping-status-div").html("<span class='"+ (lomPingStatus != 'true'?"alert-error":"alert-success")+"'>"+lomPingStatus+"</span>");
		    			
		    		}		    		
		    		$("."+assetId+"-lomping-status-div").removeClass("hidden");
		    		$("."+assetId+"-lomping-status-div").show();
		    		$('#dTable').tablesorter().trigger('update');
		    		$('#dTable').tablesorter().trigger('appendCache');
		    		
		    	} else {
		    		handleError(data.status.message);
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	$(".lomping-status-icon-refresh").addClass("hidden");
    	        $(".lomping-status-icon-refresh").hide();
		    },
		    error: function(){
		    	handleError("Faild to check lom ping status, please retry later.");
		    }
		 });
	}
    
    
    function checkRackServerPowerStatus(rackId) {
		$.ajax({
		    type:"GET",
		    url :"/reparo/assets/" + rackId+"/serverpowerstatus",
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	
		    	
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status.statusCode == 200) {
		    		for(index in data.result.result) {
		    			
		    			var lomPowerStatusInfo = data.result.result[index];
		    			var assetId = lomPowerStatusInfo._name;
		    			var powerstatus = lomPowerStatusInfo.powerstatus;
		    			if (typeof powerstatus == 'undefined'){
		    				powerstatus = "Unknown";
		    			}
		    			$("."+assetId+"-power-status-div").html("<span class='"+ (powerstatus == 'On'?"alert-success":(powerstatus == "Off"?"alert-error":"alert-info"))+"'>"+powerstatus+"</span>");
		    		}		    		
		    		$("."+assetId+"-power-status-div").removeClass("hidden");
		    		$("."+assetId+"-power-status-div").show();
		    		$('#dTable').tablesorter().trigger('update');
		    		$('#dTable').tablesorter().trigger('appendCache');
		    		
		    	} else {
		    		handleError(data.status.message);
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	$(".power-status-icon-refresh").addClass("hidden");
    	        $(".power-status-icon-refresh").hide();
		    },
		    error: function(){
		    	handleError("Faild to check asset power status, please retry later.");
		    }
		 });
	}
    
    
    function checkRackServerPingStatus(rackId) {
		$.ajax({
		    type:"GET",
		    url :"/reparo/assets/" + rackId+"/serverpingstatus",
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status.statusCode == 200) {
		    		for(index in data.result.result) {
		    			// console.log(data.result.result[index]);
		    			var serverPingStatusInfo = data.result.result[index];
		    			var assetId = serverPingStatusInfo._name;
		    			var serverPingStatus = serverPingStatusInfo.serverpingstatus;
		    			
		    			$("."+assetId+"-serverping-status-div").html("<span class='"+ (serverPingStatus == 'true'?"alert-success":(serverPingStatus == 'false'?"alert-error":""))+"'>"+serverPingStatus+"</span>");
		    			
		    		}		    		
		    		$("."+assetId+"-serverping-status-div").removeClass("hidden");
		    		$("."+assetId+"-serverping-status-div").show();
		    		$('#dTable').tablesorter().trigger('update');
		    		$('#dTable').tablesorter().trigger('appendCache');
		    		
		    	} else {
		    		handleError(data.status.message);
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	$(".serverping-status-icon-refresh").addClass("hidden");
    	        $(".serverping-status-icon-refresh").hide();
		    },
		    error: function(){
		    	handleError("Faild to check server ping status, please retry later.");
		    }
		 });
	}
    
    
    function checkRackPortStatusDashboard(rackId) {
		$.ajax({
		    type:"POST",
		    url:"/reparo/assets/" + rackId+"/portstatus",
		    data: JSON.stringify($("#portStatusResult").val()),
		    contentType: "application/json",
		    beforeSend:function(){
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status == 'OK') {
		    		var index_version = data.indexVersion;
					var dashboard_base_url = data.dashboardBaseUrl;
					var dashboard_url = dashboard_base_url + "?_g=(refreshInterval:(display:Off,pause:!f,value:0),time:(from:now-24h,mode:quick,to:now))&_a=(filters:!(('$state':(store:appState),meta:(alias:!n,disabled:!f,index:'reparo_job_stage_monitoring-*',key:index_version.keyword,negate:!f,value:'"+index_version+"'),query:(match:(index_version.keyword:(query:'"+index_version+"',type:phrase))))))";
					window.location.href = dashboard_url;
		    	} else {
		    		alert("Failed to index data or build dashboard, please retry later.");
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    },
		    error: function(){
		    }
		 });
	}
    
    function closePortStatus(targetRowCls) {
    	try {
	    	$("."+targetRowCls).addClass("hidden");
	        $("."+targetRowCls).hide();
	        
	        $("."+targetRowCls+"-clone").remove();
	    } catch(e) {
	    	console.log(e)
	    }
    }
    
    function checkPortStatusDetail(targetRowCls, assetRowCls) {
    	/*
    	try {
    		if($("."+targetRowCls).hasClass("hidden")) {
    			$("."+targetRowCls).removeClass("hidden");
    	        $("."+targetRowCls).show();
    		} else {
    			$("."+targetRowCls).addClass("hidden");
    	        $("."+targetRowCls).hide();
    		}
	    } catch(e) {
	    	console.log(e)
	    }
	    */
	    if($("."+assetRowCls+"-port-info").length != 0) {
	    	$("."+assetRowCls+"-port-info").remove();
	    	return;
	    }

	    // $(".asset-info-port-info").remove();
	    
	    $("."+targetRowCls).removeClass("hidden");
        $("."+targetRowCls).show();
        
        $("."+targetRowCls).each(function() {
			var $clone = $(this).clone();
			$clone.removeClass(targetRowCls);
		    $clone.addClass(assetRowCls+"-port-info");
		    $clone.addClass("asset-info-port-info");
		    $clone.addClass(targetRowCls+"-clone");
		    $("."+assetRowCls).after($clone);
		});
        $("."+targetRowCls).addClass("hidden");
        $("."+targetRowCls).hide();
    }
    
    function syntaxJson(data) {
		try {
			var json = JSON.parse(data);
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return "<pre>"+json+"</pre>";
			}
		} catch (e) {
		}
		return "<pre>"+data+"</pre>";
	}
	
	function syntaxJsonString(data) {
		try {
			var json = data;
			if (typeof json != 'object') {
				json = JSON.parse(data);
			}
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return json;
			}
		} catch (e) {
		}
		return data;
	}
		
</script>
<%@include file="../apifooter.jsp"%>
