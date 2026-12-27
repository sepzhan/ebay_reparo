<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062651,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
            
            try {
                loadWarrantyEndDay();
                console.log('load logical tr day finised');
            } catch (e) {
                console.log(e)
            }
        });
//]]>
</script>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null) {
%>
    <b>Rack not found.</b>
<% 
} else {
    Entity rack = result.getSingle();
    pageContext.setAttribute("rack", rack);
    if (rack.contains("ticket")) {
        pageContext.setAttribute("ticket", rack.get("ticket"));
    }
    pageContext.setAttribute("tickets", rack.getChildren("tickets"));
    pageContext.setAttribute("messages", rack.getChildren("messages"));
    
    String isCloudNativeRack = rack.get(StateConstants.CLOUD_NATIVE);
%>
    <%@include file="helpers/rackheader.jsp"%>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-certificate"></i> Rack
            <span style="float:right">
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
                <a title="Edit Rack in CMS" href="/reparo/cms/Rack/<%=rack.getName()%>"><small><i class="icon-edit"></i>edit</small></a> &nbsp;
            <% } %>
            </span>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><td><b>Assets</b></td>
                <td><a href="/reparo/assets/<%=ServletUtils.urlEncode(rack.getName())%>"><i class="icon-list"></i> <%=rack.get("servers")%> Assets</a> &nbsp;
                <span class="label label-success"><%=rack.get("managed")%></span> Managed &nbsp;
                <span class="label label-warning"><%=rack.get("unregistered")%></span> Unregistered &nbsp;
                <span class="label label-info"><%=rack.get("used")%></span> Used &nbsp;
                <span class="label label-default"><%=rack.get("free")%></span> Free
                </td></tr>
            <tr><td><b>Bootstrap Profile</b></td>
                <td><%=StringUtils.defaultString(rack.get(StateConstants.BOOTPROFILE))%></td></tr>
            <tr><td><b>Bubble</b></td>
                <td><%=StringUtils.defaultString(rack.get(StateConstants.BUBBLE))%></td></tr>
            <tr><td><b>Description</b></td>
                <td><%=StringUtils.defaultString(rack.get(StateConstants.DESCRIPTION))%></td></tr>
            <tr><td><b>Location</b></td>
                <td><%=StringUtils.defaultString(rack.get(StateConstants.LOCATION))%></td></tr>
            <tr><td><b>Logical Techrefresh Date</b></td>
                <td nowrap class="value"><a data-toggle="tooltip" id = "warrantydate"><i class="icon-refresh" style="margin-right: 10px;"></i><span>get logical techrefresh date..</span></a></td></tr>  
            <tr><td><b>Manufacturer</b></td>
                <td><%=StringUtils.defaultString(rack.get(StateConstants.MANUFACTURER))%></td></tr>
            <tr><td><b>Owner</b></td>
                <td><%=StringUtils.defaultString(rack.get(StateConstants.OWNER))%></td></tr>
            <tr><td><b>Rack Profile</b></td>
                <td><%=StringUtils.defaultString(rack.get(StateConstants.RACKPROFILE))%></td></tr>
            <tr><td><b>Cache</b></td>
                <td><%=StringUtils.defaultString(rack.get("reservedResource"))%></td></tr>
                
            <% if("true".equals(rack.get(StateConstants.CLOUD_RACK))) { %>
	            <tr>
	            	<td>
	            		<b>Cloud Native</b>
	            		<span rel="tooltip" title="<p>What is Cloud Native?</p><p>Cloud Native means 100% cloud automation ready workload.</p>"><i class="fa fa-info-circle"></i></span>
	            	</td>
	                <td><%=StringUtils.defaultString(rack.get(StateConstants.CLOUD_NATIVE))%></td>
	            </tr>
            <% } %>
            
            <tr><td><b>Switches</b></td>
                <td><%=rack.get("switches")%>
                 <a onClick="$('body').addClass('loading');" href="/reparo/racks/networkdetails/<%=ServletUtils.urlEncode(rack.getName())%>"><i class="icon-random"></i> Network Details</a>&nbsp;&nbsp;
                <a onClick="$('body').addClass('loading');" href="/reparo/racks/portdetails/<%=ServletUtils.urlEncode(rack.getName())%>"><i class="icon-screenshot"></i> Port Details</a>
    		</td></tr>
            </table>
            </div>
        </div>
    </div>
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            Monitoring Metrics
        </div>
        <div class="box-table">
            <div class="content-inner">
                <table class="table table-condensed">
                    <tr id="raw_power_osi">
                        <td><b>Total Power</b></td>
                        <td id="td_rack_osi_value">
                            <span class="label label-warning" id="td_osi_power_allocation_type">ENP</span> &nbsp;
                            <span class="label label-info" id="td_osi_power">0</span> Drawed &nbsp;
                            <span class="label label-success" id="td_osi_power_allocation">0</span> Allocated  &nbsp;
                            <span class="label label-info" id="td_osi_power_ratio_allocation">0%</span> of Allocation &nbsp;
                            <span class="label label-info" id="td_osi_power_ratio_capacity">0%</span> of Capacity &nbsp;
                            <span id="add_power_button"></span>
                            <input type="hidden" id="rackAssetId" value="" />
                            <span id="span_check_power_history" style="visibility: hidden"><a class="btn btn-link" data-toggle="collapse" href="#div_power_history" aria-expanded="false" aria-controls="div_power_history">See Power History</a></span>
                            <div id="div_power_history" class="collapse"></div>
                        </td>
                    </tr>
                    <tr>
                        <td><b>Power Efficiency</b></td>
                        <td>
                            <span class="label label-info" id="td_asset_total_power">0</span> watts &nbsp;
                            <span class="label label-info" id="td_pue">0%</span> of total
                        </td>
                    </tr>
                    <tr>
                        <td><b>Assets Power</b></td>
                        <td id="td_rack_assets">
                            <span class="label label-success" id="td_assets_nb">0 server</span> consumed
                            <span class="label label-info" id="td_assets_total">0 </span>watts
                        </td>
                    </tr>
                    <tr>
                        <td><b>Switch Power</b></td>
                        <td>
                            <span class="label label-success" id="td_switch_nb">0 switch</span> consumed
                            <span class="label label-info" id="td_switch_total">0 </span>watts
                        </td>
                    </tr>
                </table>
            </div>
        </div>
    </div>
    <%@include file="helpers/tickets.jsp"%>
    <%@include file="helpers/activity.jsp"%>

    <script type="text/javascript">
        $("[rel=tooltip]").tooltipster({contentAsHTML: true});
        $(function(){
            //load_power_data();
        });

        function loadPowerHistory(){
            var assetid = $("#rackAssetId").val();
            $.ajax({
                url:"/reparo/v2/utilization/power/search/history?output=json",
                data:'["'+assetid+'"]',
                contentType:"application/json",
                type: 'POST',
                dataType : 'JSON',
                cache : false,
                success:function(data){
                    if(data.hasOwnProperty(assetid)){
                        generatePowerChart(data[assetid]);
                        $("#span_check_power_history").css("visibility","");
                    }
                },
                error:function(){

                }
            });
        }
        
        
        function loadWarrantyEndDay(){                        
            $.ajax({
                url : '/reparo/assets/assetwarrantydate/<%=rack.getName()%>',
                processData : false,
                contentType : false,
                type : 'GET',
                dataType : 'JSON',
                cache : false,
                success : function(data) {
                    try {
                        if(data.result.metadata.oow == "true"){
                        	  $("#warrantydate").html("<font color=\"red\">" + data.result.metadata.date + "</font>");
                        	  $(".tf_warning").removeClass("hidden");
        					  $(".tf_warning").show();
                        } else{
                        	  if(data.result.metadata.date){
                        		  $("#warrantydate").html("<font color=\"black\">" + data.result.metadata.date + "</font>");
                        	  } else {
                        		  $("#warrantydate").html("<font color=\"black\">(Empty field in SNOW)</font>");
                        	  }
                        }

                    } catch (e) {
                        	$("#warrantydate").html("Error");
                    }
                    
                },
                error : function(err) {
                    $("#warrantydate").html("Unknown");
                }
            });
        }


        function generatePowerChart(powerHistory){
            var yAxisTitle = '';
            var powerSerie = [];
            var maxValue=10;
            var minValue =40000;
            if(powerHistory.length>0){
                for(var i =powerHistory.length-1; i>=0; i--){
                    if(powerHistory[i].status=='OK'){
                        powerSerie.push([powerHistory[i].createDate,parseFloat(powerHistory[i].value)]);
                        if(yAxisTitle.length==0&&(powerHistory[i].Comments&&powerHistory[i].Comments!='')){
                            yAxisTitle = powerHistory[i].Comments;
                        }
                        if(parseFloat(powerHistory[i].value)>maxValue){
                            maxValue = parseFloat(powerHistory[i].value)+10;
                        }
                        if(parseFloat(powerHistory[i].value)<minValue){
                            minValue = parseFloat(powerHistory[i].value) -10;
                        }

                    }else{
                        powerSerie.push([powerHistory[i].osisoftPickTime,0]);
                    }
                }
                if(minValue<0||minValue==40000){
                    minValue=0;
                }
                if(yAxisTitle.length==0){
                    yAxisTitle='Rack Power';
                }
                $('#div_power_history').highcharts({
                    title:{text:''},
                    chart:{zoomType: 'xy',type: 'spline'},
                    legend:{layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},
                    xAxis:{
                        type:'datetime',
                        labels:{
                            overflow: 'justify'
                        },
                        title:{
                            text:''
                        },
                        dateTimeLabelFormats:{
                            hour: '%H:%M',
                            day: '%e. %b'
                        },
                    },
                    tooltip:{
                        valueSuffix: 'watts'
                    },
                    yAxis:{
                        title:{
                            text: 'Rack Power Measurement'
                        },
                        min:minValue,
                        max:maxValue
                    },
                    plotOptions: {
                        spline: {
                            dataLabels: {
                                enabled: true
                            },
                            enableMouseTracking: true,
                            states: {
                                hover: {
                                    lineWidth: 5
                                }
                            }
                        },
                    },
                    series:[{
                        name:yAxisTitle,
                        data:powerSerie,
                        zones:[{
                            value: 10,
                            color: '#FE2E2E'
                        },{
                            value: 80,
                            color: '#FAAC58'
                        }, {
                            color: '#7cb5ec'
                        }]
                    }]
                });
            }
        }

        function load_power_data(){
            $.ajax({
                url:"/reparo/v2/utilization/rack/power/search?output=json",
                data:'{"racks":["<%=rack.getName()%>"]}',
                contentType:"application/json",
                type: 'POST',
                dataType : 'JSON',
                cache : false,
                success:function(data){
                    if(data.length>0){
                        var rackPowerData = data[0];
                        //get rack level data
                        var osiPowerStr = rackPowerData.value;
                        var capacityStr = rackPowerData.capacity;
                        var allocationStr = rackPowerData.allocation;
                        var allocationType = rackPowerData.allocationType;
                        var rackAssetId = rackPowerData.deviceId;

                        var allocation = parseFloat(allocationStr);
                        var osiPower = parseFloat(osiPowerStr);
                        var capacity = parseFloat(capacityStr);

                        var allocationRatio = 0;
                        if(allocation>0){
                            allocationRatio = osiPower/allocation*100;
                        }
                        var capacityRatio = 0;
                        if(capacity>0){
                            capacityRatio = osiPower/capacity*100;
                        }

                        $("#td_osi_power_allocation_type").html(allocationType);
                        $("#td_osi_power").html(osiPower);
                        $("#td_osi_power_allocation").html(allocation);
                        $("#td_osi_power_ratio_allocation").html(Math.ceil(allocationRatio)+"%");
                        $("#td_osi_power_ratio_capacity").html(Math.ceil(capacityRatio)+"%");
                        $("#rackAssetId").val(rackAssetId);

                        //get conponents usage
                        var assetsTotalStr = rackPowerData.assetTotalPower;
                        var assetsTotal = parseFloat(assetsTotalStr);
                        var assetsTotalRatio = assetsTotal/osiPower*100;
                        $("#td_asset_total_power").html(assetsTotal)
                        $("#td_pue").html(Math.ceil(assetsTotalRatio)+"%");

                        //get server level data
                        var rackBreakDown = rackPowerData.rackBreakDown;
                        var totalServerConsumption = 0;
                        var assetCount=0;
                        var totalSwitchConsumption = 0;
                        var switchCount=0;
                        if(rackBreakDown.length>0){
                            for(var i=0;i<rackBreakDown.length;i++){
                                var assetPower = rackBreakDown[i];
                                if(assetPower.status=="OK"){
                                    var consumption = parseFloat(assetPower.value);
                                    if(assetPower.deviceType=="Server"){
                                        totalServerConsumption+=consumption;
                                        if(consumption>0){
                                            assetCount++;
                                        }
                                    }else if(assetPower.deviceType=="Network Equipment"){
                                        totalSwitchConsumption+=consumption;
                                        switchCount++
                                    }
                                }
                            }
                        }
                        $("#td_assets_nb").html(assetCount);
                        $("#td_assets_total").html(Math.ceil(totalServerConsumption));
                        $("#td_switch_nb").html(switchCount);
                        $("#td_switch_total").html(Math.ceil(totalSwitchConsumption));
                        //get switch level data
                    }
                    check_if_is_candidate();
                },
                error:function(){

                }
            })
        }

        function check_if_is_candidate(){
            $.ajax({
                url:"/reparo/v2/utilization/rackCandidateState/<%=rack.getName()%>",
                contentType:"application/json",
                type:'GET',
                dataType:'JSON',
                cache:'false',
                success:function(data){
                    var isPowerReadingCandidate = data.POWER_READING_SHARK;
                    if(!isPowerReadingCandidate){
                        var rackid = "<%=rack.getName()%>";
                        $("#add_power_button").html('<button type=\"button\" class=\"btn btn-link\" onclick="add_to_power_reading(\''+rackid+'\')">Enable Power Reading</button>');
                    } else{
                        loadPowerHistory();
                    }
                },
                error:function(data){

                }
            })
        }

        function add_to_power_reading(rackId){
            $.ajax({
                url:"/reparo/v2/utilization/power/racks",
                data:'["<%=rack.getName()%>"]',
                contentType:"application/json",
                type: 'PUT',
                dataType : 'JSON',
                cache : false,
                success:function(){
                    $('#add_power_button').html("Added");
                },
                error:function(){
                    $('#add_power_button').html('<button type=\"button\" class=\"btn btn-link\" onclick="add_to_power_reading(\''+rackId+'\')">Retry</button>');
                }
            });
        }

    </script>


<% } %>
</div>


<%@include file="../apifooter.jsp"%>

