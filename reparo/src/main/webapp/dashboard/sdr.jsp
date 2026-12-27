<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="sel" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> SDR Query
        </div>
        <div class="box-table">
        <div class="content-inner">
        Reparo has a frequent sensor collection and provide a search functionality to support search pattern Name=Status like 'VBAT=lnr|VBAT=ok' or 'Battery.needalert=true'.
        <br>Filter can be like assetid:@ASSET00502033 ASSET00514805,sku:=P2G5-Hyve-T41S-2U-CFG,rackid:=LVS:LVS01:01-400:31:07,manufacturer:=hyve
        <br/><br/>
        <form id="query">
        <table border=0 cellpadding=2 cellspacing=2>
           <tr valign=top>
            <td>
               <div>
               <textarea id="keywords" name="keywords" class="span11" placeholder="Battery.needalert=true" rows="1" required style="width:400px;"></textarea>
               <div id="search_panel">
                
               </div>
               </div>
            	
            </td>
             <td>
                <textarea id="filter" name="filter" class="span11" placeholder="assetid:@ASSET00502033 ASSET00514805,sku:=P2G5-Hyve-T41S-2U-CFG,manufacturer:=hyve" rows="1" required style="width:600px;"></textarea>
             </td>
            </tr>
            <tr>
            
            </tr>
        </table>
        </form>
        </div>
        </div>
    </div>
   
    
</div>
<div style="margin-top: 20px;">
<table>
<tr style="display:none">
  <td>
   Time Range&nbsp;&nbsp;&nbsp;
  </td>
  <td>
   <input type="text"  name="start" style="width:200px;margin:0;" id="start">&nbsp;&nbsp;&nbsp;&nbsp;
  </td>
  <td>
    <input type="text"  name="end"  style="width:200px;margin:0;" id="end">
  </td>
</tr>



 <tr>
 	<td><input type="checkbox" style="margin-top: -2px" name="cbAll" id="cbAll" onclick="checkTypes(this)" style="display: inline;" checked="checked"/> All &nbsp;&nbsp;</td>
    <td><input type="checkbox" style="margin-top: -2px" name="cbBattery" id="cbBattery" onclick="checkTypes(this)" style="display: inline;"/> Battery &nbsp;&nbsp;</td>
    <td><input type="checkbox" style="margin-top: -2px" name="cbCPU" id="cbCPU" onclick="checkTypes(this)" style="display: inline;"/> CPU &nbsp;&nbsp;</td>
    <td><input type="checkbox" style="margin-top: -2px" name="cbMEM" id="cbMEM" onclick="checkTypes(this)" style="display: inline;"/> Memory &nbsp;&nbsp;</td>
    <td><input type="checkbox" style="margin-top: -2px" name="cbHDD" id="cbHDD" onclick="checkTypes(this)" style="display: inline;"/> HDD &nbsp;&nbsp;</td>
    
    <td><input type="checkbox" style="margin-top: -2px" name="cbPSU" id="cbPSU" onclick="checkTypes(this)" style="display: inline;"/> PSU &nbsp;&nbsp;</td>
    <td><input type="checkbox" style="margin-top: -2px" name="cbPOW" id="cbPOW" onclick="checkTypes(this)" style="display: inline;"/> POWER &nbsp;&nbsp;</td>
    <td><input type="checkbox" style="margin-top: -2px" name="cbFAN" id="cbFAN" onclick="checkTypes(this)" style="display: inline;"/> FAN &nbsp;&nbsp;</td>
    <td><input type="checkbox" style="margin-top: -2px" name="cbTEMP" id="cbTEMP" onclick="checkTypes(this)" style="display: inline;"/> TEMP &nbsp;&nbsp;</td>
    <td><input type="checkbox" style="margin-top: -2px" name="cbVOL" id="cbVOL" onclick="checkTypes(this)" style="display: inline;"/> VOL &nbsp;&nbsp;</td>
 </tr>
 <tr><td colspan="3"><input class="btn btn-primary" id="searchButton" style="position:relative;top:10px;width:180px" onclick="selSearch()" value="Search"></td></tr>
</table>
</div>
<div id= "content" style="width: 100%;margin-top: 20px;"></div>
 
<%@include file="../../apifooter.jsp"%>

<script type="text/javascript">

available_search_tags = ["Battery.needalert=true","VBAT=lnr|VBAT=ok"]
total_items = available_search_tags.length;                         

function checkTypes(box) {
	if($(box).prop('name').indexOf('All')!=-1 && $(box).prop('checked')){
		$("input[type=checkbox]").each(function() {
			if($(this).prop('name').indexOf('All')==-1){
				$(this).prop("checked", false);
			}
		});
	};
	
	if($(box).prop('name').indexOf('All')==-1 && $(box).prop('checked')){
		$("#cbAll").prop("checked", false);
	};
}

function checkTags(value) {
	searchkey = $("#keywords").val().toLowerCase();
	if(searchkey == '') return -1;
    return value.toLowerCase().indexOf(searchkey) >=0;
}

$(document).ready(function() {
	$("#query").next().remove();
	$("#start").datepicker({ dateFormat: 'mm/dd/yy' });
	$("#end").datepicker({ dateFormat: 'mm/dd/yy' });
	
	$("#keywords").on("keyup", function() {

	   html_result="";
	   $('.tags').each(function(){
			  $(this).remove(); 
		   });
	   tags = available_search_tags.filter(checkTags);
	   if(tags.length == total_items) {
		   $('.tags').each(function(){
			  $(this).remove(); 
		   });
		   return;
	   }
	   for(var i = 0; i < tags.length;i++) {
		   html_result+= "<div class='tags'><span onclick='addTag(this)'><a>"+tags[i]+"</a></span></div>";
	   }
	   
	   $("#search_panel").after(html_result);
	  });
})

function addTag(Obj){
	$("#keywords").val($(Obj).text());
	$('.tags').each(function(){
		  $(this).remove(); 
	});
	
	
}
function selSearch(){
	key = $('#keywords').val();
	if(!key){
		key='.*';
	}
	serachKeys = encodeURIComponent(key);
	startTime = $('#start').val()
	endTime = $('#end').val()
	filter = $('#filter').val();
	cbAll = $("input[name='cbAll']:checked").val();
	cbBattery = $("input[name='cbBattery']:checked").val();
	cbCPU = $("input[name='cbCPU']:checked").val();
	cbMEM = $("input[name='cbMEM']:checked").val();
	cbHDD = $("input[name='cbHDD']:checked").val();
	cbPSU = $("input[name='cbPSU']:checked").val();
	cbPOW = $("input[name='cbPOW']:checked").val();
	cbFAN = $("input[name='cbFAN']:checked").val();
	cbTEMP = $("input[name='cbTEMP']:checked").val();
	cbVOL = $("input[name='cbVOL']:checked").val();
	$('#searchButton').attr('disabled',"true");
	$("#content").empty();
	$.ajax({
		url : '/reparo/v2/heatmap/sdrsearch/'+serachKeys+"?filter="+filter+"&cbAll="+cbAll+"&cbHDD="+cbHDD+"&cbPSU="+cbPSU+"&cbPOW="+cbPOW+"&cbFAN="+cbFAN+"&cbTEMP="+cbTEMP+"&cbVOL="+cbVOL+"&cbBattery="+cbBattery+"&cbCPU="+cbCPU+"&cbMEM="+cbMEM+"&startTime="+startTime+"&endTime="+endTime,
		processData : false,
		contentType : false,
		type : 'GET',
		dataType : 'html',
		cache : false,
		success : function(data) {
			$("#content").html(data);
			$('#searchButton').removeAttr("disabled"); 
		},
		error : function(err) {
			$('#searchButton').removeAttr("disabled"); 
			handleError(err.description);
		}
	});
}
</script>