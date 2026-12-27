<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%
	// Read incoming parameters
	String jobId = StringUtils.defaultString(request.getParameter("jobId"));
	boolean anyParam = false;

	if(jobId.length() > 0){
		anyParam = true;
	}
%>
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
            sel log on specific job id or filter
        <br/><br/>
        <form id="query">
        <table border=0 cellpadding=2 cellspacing=2>
           <tr valign=top>
               <td>
                   <textarea id="jobid" name="filter" class="span11" placeholder="Job Id" rows="1" required style="width:600px;"><%= StringEscapeUtils.escapeHtml(jobId) %></textarea>
               </td>
            </tr>
            <tr>
            
            </tr>
        </table>
		<input type="hidden" id="autoSearchFlag" value="<%= anyParam?"1":"0" %>" />
        </form>
        </div>
        </div>
    </div>
   
    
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


	var autoSearch = $('#autoSearchFlag').val() === '1';
	if(autoSearch){
		selSearch();
	}
	
	$("#jobid").on("keyup", function() {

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
	$("#jobid").val($(Obj).text());
	$('.tags').each(function(){
		  $(this).remove(); 
	});
	
	
}
function selSearch(){
    jobId = encodeURIComponent($('#jobid').val().split('\n').join(','))
	startTime = $('#start').val()
	endTime = $('#end').val()
	filter = $('#filter').val();
	resultType = $("input[name='resultStyle']:checked").val();
	$('#searchButton').attr('disabled',"true");
	$("#content").empty();
	$.ajax({
		url : '/reparo/v2/heatmap/selhistorysearch/'+jobId,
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