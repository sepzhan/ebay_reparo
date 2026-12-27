<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="sel" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> SEL Query
        </div>
        <div class="box-table">
        <div class="content-inner">
        Reparo has a frequent sel log collection and provide a search functionality to support different search criterias,such as asset query,
        error types like 'Uncorrectable|Failure|Ac lost' query.
        <br/><br/>
        <form id="query">
        <table border=0 cellpadding=2 cellspacing=2>
           <tr valign=top>
            <td>
               <div>
               <textarea id="keywords" name="keywords" class="span11" placeholder="ASSET00999999,Uncorrectable,AC lost,etc" rows="1" required style="width:500px;"></textarea>
               <div id="search_panel">
                
               </div>
               </div>
            	
            </td>
             <td>
                <textarea id="filter" name="filter" class="span11" placeholder="bmcversion:=3,sku:=P2G5-Hyve-T41S-2U-CFG,manufacturer:=hyve" rows="1" required style="width:500px;"></textarea>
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
<tr>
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
 	<td><input type="radio" name="resultStyle" value="0"  style="display: inline;" checked="checked"/> Default &nbsp;&nbsp;</td>
    <td><input type="radio" name="resultStyle" value="1"  style="display: inline;"/> Show Last Event &nbsp;&nbsp;</td>
    <td><input type="radio" name="resultStyle" value="2"  style="display: inline;"/> Show All Events &nbsp;&nbsp;</td>
    <td><input type="radio" name="resultStyle" value="3"  style="display: inline;"/> Show Unique events (last)</td>
 </tr>
 <tr><td colspan="3"><input class="btn btn-primary" id="searchButton" style="position:relative;top:10px;width:180px" onclick="selSearch()" value="Search"></td></tr>
</table>
</div>
<div id= "content" style="width: 100%;margin-top: 20px;"></div>
 
<%@include file="../../apifooter.jsp"%>

<script type="text/javascript">

available_search_tags = ["AC Lost", "Correctable ECC", "Uncorrectable ECC", "Battery Low", "Bus Uncorrectable error","IERR","Transition to Critical from less severe","Transition to Non-recoverable from less severe",
                         "Transition to Non-recoverable","Lower Non-recoverable going low","Upper Non-recoverable going high",
                         "Throttled","Drive Fault","Failure detected","Unknown Error", "logging limit reached"]
total_items = available_search_tags.length;                         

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
	serachKeys = encodeURIComponent($('#keywords').val().split('\n').join(','))
	startTime = $('#start').val()
	endTime = $('#end').val()
	filter = $('#filter').val();
	resultType = $("input[name='resultStyle']:checked").val();
	$('#searchButton').attr('disabled',"true");
	$("#content").empty();
	$.ajax({
		url : '/reparo/v2/heatmap/selsearch/'+serachKeys+"?filter="+filter+"&resultType="+resultType+"&startTime="+startTime+"&endTime="+endTime,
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