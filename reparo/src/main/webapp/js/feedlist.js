//feed-list object
var feedList = new Object();
feedList.init = function () {
   this.items = new Object();
   var packed=this.getCookie("fl-reparo")
   if(packed && packed != "empty"){
      var splitItems = packed.split("^")
      if (splitItems) {
         for (var i = 0; i < splitItems.length; i++) {
            var parts = splitItems[i].split("=");
            if (parts && parts.length == 2) {
               this.items[unescape(parts[0])] = unescape(parts[1]);
            }
         }
         if (document.getElementById("feedListCount")) {
            var count = this.count();
            document.getElementById("feedListCount").childNodes[0].nodeValue=count;
         }
      }
   }
}
// leading zeros
feedList.lz = function(x) {
    var t = String(x);
    return t.length == 1 ? "0" + t : t;
}
feedList.edit = function(add, id) {
   var outState = 0;
   this.init();
   if (add && this.count() < 50) {
      var d = new Date();
      this.items[id] = '' + d.getFullYear() + this.lz(d.getMonth()+1) + this.lz(d.getDate()) + this.lz(d.getHours()) + this.lz(d.getMinutes()) + this.lz(d.getSeconds());
      outState = 1
   } else {
      delete this.items[id];
      outState = 0
   }
   this.setCookie("fl-reparo", this.toString(), 730, "/");

   if (document.getElementById("feedListCount")) {
      var count = this.count();
      document.getElementById("feedListCount").childNodes[0].nodeValue=count;
   }

   return outState;
}
feedList.contains = function(id) {
   return typeof(this.items[id]) != 'undefined';
}
feedList.toString = function () {
   var out="";
   for (id in this.items) {
      if (out!="") out += "^";
      out += escape(id) + "=" + escape(this.items[id]);
   }
   if (out=="") out="empty";
   return out;
}
feedList.get = function (typeid) {
   var out="";
   for (id in this.items) {
      if (id.indexOf(typeid) == 0) {
         if (out!="") out += " ";
         out += escape(id.substring(typeid.length));
      }
   }
   return out;
}
feedList.count = function (count) {
   if(count != undefined && count != null && count != '') return count;
   var s = this.getCookie("fl-reparo");
   if (s==null || s.length==0 || s=="empty") return 0;
   var parts = s.split("^");
   if (parts==null) return 0;
   return parts.length;
}
feedList.feed='';
feedList.feedIt='';
feedList.over = function(elem) {
    if(elem.className=='feedoff') elem.className='feedhover';
}
feedList.over = function(elem) {
    if(elem.className=='feedhover') elem.className='feedoff';
}
feedList.click = function(elem , external) {
	if(external != undefined && external != null){
		feedList.edit(false, elem);
	}else{
		var isAdd = (elem.className=='feedhover'||elem.className=='feedoff');
	    var isAdded = feedList.edit(isAdd, elem.id);
	    elem.className=(isAdded?'feedon':'feedoff');

	    var msg = document.getElementById('msg' + elem.id);
	    if (msg) {
	        msg.childNodes[0].nodeValue=(isAdded?feedList.feed:feedList.feedIt);
	    }
	}
    
}
feedList.getCookie = function(name) {
   var start = document.cookie.indexOf(name+"=");
   var len = start+name.length+1;
   if ((!start) && (name != document.cookie.substring(0,name.length))) return null;
   if (start == -1) return null;
   var end = document.cookie.indexOf(";",len);
   if (end == -1) end = document.cookie.length;
   return unescape(document.cookie.substring(len,end));
}

feedList.setCookie = function(name,value,expires,path,domain,secure) {
    expires = expires * 60*60*24*1000;
    var today = new Date();
    var expires_date = new Date( today.getTime() + (expires) );
    var cookieString = name + "=" +escape(value) +
       ( (expires) ? ";expires=" + expires_date.toGMTString() : "") +
       ( (path) ? ";path=" + path : "") +
       ( (domain) ? ";domain=" + domain : "") +
       ( (secure) ? ";secure" : "");
    document.cookie = cookieString;
}

function addCustomFeed(id) {
    var inlist = feedList.contains(id);
    if (!inlist && id != undefined && id != null && id != '') {   
        feedList.edit(true, id);
        return true;
    }
    return false;
}
function writeFeedBox(id, refresh) {
    var inlist = feedList.contains(id);
    if (feedList.feed != '' || feedList.feedIt != '') {
        return '<span class="'+(inlist?"feedon":"feedoff")+'" id="'+id+'" onmouseover="feedList.over(this)" onmouseout="feedList.over(this)" onclick="feedList.click(this);' + ((refresh) ? 'document.location.reload(true);' : '') + '"> <img style="vertical-align:top" width="17" height="13" src="/img/spacer.gif"><span class="msg" id="msg'+id+'">'+(inlist?feedList.feed:feedList.feedIt)+'</span></span>';
    } else {
        return '<span class="'+(inlist?"feedon":"feedoff")+'" id="'+id+'" onmouseover="feedList.over(this)" onmouseout="feedList.over(this)" onclick="feedList.click(this);' + ((refresh) ? 'document.location.reload(true);' : '') + '"> <img style="vertical-align:top" width="20" height="20" src="/img/spacer.gif"></span>';
    }
}
