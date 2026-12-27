<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="sel" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> Disk Smart Query
        </div>
        <div class="box-table">
        <div class="content-inner">
        Reparo has a frequent asset disk smart metrics collection and provide a search functionality to support different search pattern, such as asset id query like 'ASSET00999999',
        attribute name query like 'Raw_Read_Error_Rate'.
        <br/><br/>
        <form id="query">
        <table border=0 cellpadding=2 cellspacing=2>
           <tr valign=top>
            <td>
               <div>
               <textarea id="keywords" name="keywords" class="span11" placeholder="ASSET00999999,Raw_Read_Error_Rate,smartStatus,lifeUsed,etc" rows="1" required style="width:500px;"></textarea>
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
 <tr><td colspan="3"><input class="btn btn-primary" id="searchButton" style="position:relative;top:10px;width:180px" onclick="selSearch()" value="Search"></td></tr>
</table>
</div>
<div id= "content" style="width: 100%;margin-top: 20px;"></div>
 
<%@include file="../../apifooter.jsp"%>

<script type="text/javascript">

available_search_tags = ["Raw_Read_Error_Rate", "Reallocated_Event_Count", "smartStatus", "lifeUsed"]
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
	filter = $('#filter').val();
	$('#searchButton').attr('disabled',"true");
	$("#content").empty();
	$.ajax({
		url : '/reparo/v2/heatmap/smartsearch/'+serachKeys+"?filter="+filter,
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