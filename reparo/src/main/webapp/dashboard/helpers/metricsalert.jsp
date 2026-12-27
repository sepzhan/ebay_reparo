<%@page import="java.util.List" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.Arrays" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>

<style type="text/css">
 .metricbox{
  line-height:25px;
  border:1px solid #e1e3e2;
  padding:5px;
  height:30px;
  text-align:center;
  max-width: 60px;
  min-width: 30px;
  border-radius:5px 5px 5px 5px;
  box-shadow: 3px 3px 2px 1px rgba(34, 25, 25, 0.5);
  display:inline-block;
  margin-left:5px;
  margin-bottom:10px;
  font-weight: bold;
}  

.healthysensor{
  color: #468847;
  background-color: #dff0d8;
  border-color: #dff0d8;
}

.disablesensor{
  background-color:#A9A9A9;
  border-color:	#A9A9A9;
}

.warningsensor{
   background-color:#FFFF00;
   border-color:#FFFF00;
}

.alertedsensor{
   background-color:#DC143C;
   border-color:#DC143C;
}

.tip{
   margin:20px;
   border-width: 1px;
   border-radius: 3px 3px 3px 3px;
}
.category tr td {
  padding: 5px 15px;
  font-size: 12px;
  font-family: Verdana;
}
</style>
<% 
Entity metricEntity = null;
if(null != pageContext.getAttribute("metrics")) {
    metricEntity = (Entity)pageContext.getAttribute("metrics");
}else {
	EntityResponse alertResponse = (EntityResponse)pageContext.findAttribute("it");
	if(null != alertResponse){
		String action = alertResponse.getAction();
		if(StringUtils.equalsIgnoreCase(action, "assetmetricalerts")){
			EntityResult alertResult = (alertResponse.getResult() == null || alertResponse.getResult().getResult() == null || alertResponse.getResult().getTotalNum() == 0) ?  null : alertResponse.getResult();
			if(null != alertResult){
				metricEntity = alertResult.getSingle();
			}
		}
	}
}

List<String> metricAlerts = new ArrayList<String>();
if(null != metricEntity){
	for(String key : metricEntity.getKeys()){
		if(StringUtils.endsWithIgnoreCase(key, "needalert")){
			metricAlerts.add(key);
		}
	}
}
List<String> faultyItems = new ArrayList<String>();
if(metricEntity.contains("faultyitems")){
	faultyItems = Arrays.asList(StringUtils.split(metricEntity.get("faultyitems"), ","));
}


String assetid = "";
if(null != metricEntity){
	assetid = metricEntity.getName();
}%>


<div class="span11 box" style="margin:4px">
    <div class="box-header" style="background:#EFEFEF">
        <i class="icon-bell"></i> Monitoring Matrix
        <span style="float: right">
            <a href="/reparo/v2/heatmap/metricsdetail/<%=assetid%>" target="_blank"><small><i class="icon-edit"></i>details</small></a>
        </span>
    </div>
    <div class="box-table">
        <div class="content-inner">
            <table class="table table-condensed">
                <tr>
                    <td nowrap class="span3"><b>Sensor Alerts</b></td>
                    <td>
                        <%if (metricAlerts.size() > 0) {%>
                            <div class="box-table">
                                <div style="margin-bottom: 5px;"></div>
                                <%
                                    for (String alert : metricAlerts) {
                                        String alertClass = "healthysensor";
                                        String item = alert.split("\\.")[1];
                                        String alertStatus = metricEntity.get(alert);
                                        alertClass = StringUtils.equalsIgnoreCase(alertStatus, "true") ? "warningsensor" : StringUtils.equalsIgnoreCase(alertStatus, "false") ? "healthysensor" : "disablesensor";
                                        if (faultyItems.contains(alert)) {
                                            alertClass = "alertedsensor";
                                        }
                                %>
                                <div class="metricbox <%=alertClass%>"><%=item.toUpperCase()%>
                                </div>

                                <%}%>
                                <div style="margin-left:10px; display: inline-block;width:10px;height:10px; padding-top:5px;"><i
                                        class="icon-circle-arrow-down" onmouseover="desc_show()" onmouseleave="desc_hide()"></i>
                                </div>
                                <div class="tip" style="margin-bottom: 5px; display: none;">
                                    <div style="padding: 5px 15px; margin-bottom:5px; font-weight: bold; font-family: Verdana;">
                                        Metric alerts show the checked hardware components status change. Designated to be below
                                        categories.<br/></div>

                                    <table class="table category" style="padding: 5px 15px;">
                                        <tr>
                                            <td>
                                                <div class="metricbox alertedsensor" style="height: 10px;"></div>
                                            </td>
                                            <td>detected sensor issue.</td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="metricbox warningsensor" style="height: 10px;"></div>
                                            </td>
                                            <td>detected sensor status changes from ok to abnormal.</td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="metricbox healthysensor" style="height: 10px;"></div>
                                            </td>
                                            <td>status has no change and stays in ok compared with last health status.</td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="metricbox disablesensor" style="height: 10px;"></div>
                                            </td>
                                            <td>not able to get component status may due it's disabled or has issues. If all
                                                components are grey,either an indicative of lom issue or failure to collect
                                                metric
                                            </td>
                                        </tr>
                                    </table>

                                </div>
                            </div>
                        <%}%>
                    </td>
                </tr>
<!--                 <tr>
                    <td nowrap class="span3"><b>Power</b></td>
                    <td nowrap class="value" id="powerValue"><i class="icon-refresh" style="margin-right: 10px;"></i><span>Loading power value</span></td>
                </tr> -->
            </table>
        </div>
    </div>
</div>






<script type="text/javascript">
function desc_show(){
	$(".tip").show(100);
}
function desc_hide(){
	$(".tip").hide(100);
}

function add_to_power_reading(){
    $.ajax({
        url:"/reparo/v2/utilization/power/assets",
        data:'["<%=assetid%>"]',
        contentType:"application/json",
        type: 'PUT',
        dataType : 'JSON',
        cache : false,
        success:function(){
            $('#powerValue').html("Asset is ready for power reading, the data will be available in maximum 10 min");
        },
        error:function(){
            $('#powerValue').html('<button type=\"button\" class=\"btn btn-link\" onclick="add_to_power_reading()">Retry</button>');
        }
    });
}

function check_if_is_candidate(haspowerdata){
    $.ajax({
        url:"/reparo/v2/utilization/assetCandidateState/<%=assetid%>",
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
                    $('#powerValue').append('<button type=\"button\" class=\"btn btn-link\" onclick="add_to_power_reading()">Enable Power Reading</button>');
                }else if(!haspowerdata){
                    $('#powerValue').html('Asset is ready for power reading, the data will be available in soon');
                }
            }
        },
        error:function(){

        }
    });
}

function load_power_data(){
    var haspowerdata=false;
    $.ajax({
        url:"/reparo/v2/utilization/power/search",
        data:'["<%=assetid%>"]',
        contentType:"application/json",
        type: 'POST',
        dataType : 'JSON',
        cache : false,
        success:function(data){
            if(data.length>0){
                var powerData = data[0];
                var powerValue;
                if(powerData.status=="OK"){
                    powerValue = powerData.value+" watts";
                    if(powerData.comments.length>0){
                        powerValue += " ("+powerData.comments+")"
                    }
                }else if(powerData.status=="NOT SUPPORTED"){
                    powerValue="The sku"+powerData.sku+" is not supported for power reading";
                }else{
                    powerValue="Impossible to get power data, need to fix lom first";
                }
                $('#powerValue').html(powerValue);
                haspowerdata=true;
            }else{
                $('#powerValue').html('');
            }
            check_if_is_candidate(haspowerdata);
        },
        error:function(){
            check_if_is_candidate(false);
        }
    });



}

</script>

