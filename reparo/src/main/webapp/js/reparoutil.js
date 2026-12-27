// String prototypes from: http://www.tek-tips.com/faqs.cfm?fid=6620
String.prototype.startsWith = function(str) {
	return (this.match("^"+str)==str)
}
String.prototype.endsWith = function(str) {
	return (this.match(str+"$")==str)
}

// The constructor function: creates a cookie object for the specified
// document, with a specified name and optional attributes.
// Arguments:
//   document: The Document object that the cookie is stored for. Required.
//   name:     A string that specifies a name for the cookie. Required.
//   hours:    An optional number that specifies the number of hours from now
//             that the cookie should expire.
//   path:     An optional string that specifies the cookie path attribute.
//   domain:   An optional string that specifies the cookie domain attribute.
//   secure:   An optional Boolean value that, if true, requests a secure cookie.
//
function Cookie(document, name, hours, path, domain, secure)
{
    // All the predefined properties of this object begin with '$'
    // to distinguish them from other properties which are the values to
    // be stored in the cookie.
    this.$document = document;
    this.$name = name;
    if (hours)
        this.$expiration = new Date((new Date()).getTime() + hours*3600000);
    else this.$expiration = null;
    if (path) this.$path = path; else this.$path = null;
    if (domain) this.$domain = domain; else this.$domain = null;
    if (secure) this.$secure = true; else this.$secure = false;
}

// This function is the store() method of the Cookie object.
Cookie.prototype.store = function () {
    // First, loop through the properties of the Cookie object and
    // put together the value of the cookie. Since cookies use the
    // equals sign and semicolons as separators, we'll use colons
    // and ampersands for the individual state variables we store 
    // within a single cookie value. Note that we escape the value
    // of each state variable, in case it contains punctuation or other
    // illegal characters.
    var cookieval = "";
    for(var prop in this) {
        // Ignore properties with names that begin with '$' and also methods.
        if ((prop.charAt(0) == '$') || ((typeof this[prop]) == 'function')) 
            continue;
        if (cookieval != "") cookieval += '&';
        cookieval += prop + ':' + escape(this[prop]);
    }

    // Now that we have the value of the cookie, put together the 
    // complete cookie string, which includes the name and the various
    // attributes specified when the Cookie object was created.
    var cookie = this.$name + '=' + REPAROBase64.encode(cookieval);
    if (this.$expiration)
        cookie += '; expires=' + this.$expiration.toGMTString();
    if (this.$path) cookie += '; path=' + this.$path;
    if (this.$domain) cookie += '; domain=' + this.$domain;
    if (this.$secure) cookie += '; secure';

    // Now store the cookie by setting the magic Document.cookie property.
    this.$document.cookie = cookie;
}

// This function is the load() method of the Cookie object.
Cookie.prototype.load = function() { 
    // First, get a list of all cookies that pertain to this document.
    // We do this by reading the magic Document.cookie property.
    var allcookies = this.$document.cookie;
    if (allcookies == "") return false;

    // Now extract just the named cookie from that list.
    var start = allcookies.indexOf(this.$name + '=');
    if (start == -1) return false;   // Cookie not defined for this page.
    start += this.$name.length + 1;  // Skip name and equals sign.
    var end = allcookies.indexOf(';', start);
    if (end == -1) end = allcookies.length;
    var cookieval = REPAROBase64.decode(allcookies.substring(start, end));

    // Now that we've extracted the value of the named cookie, we've
    // got to break that value down into individual state variable 
    // names and values. The name/value pairs are separated from each
    // other by ampersands, and the individual names and values are
    // separated from each other by colons. We use the split method
    // to parse everything.
    var a = cookieval.split('&');    // Break it into array of name/value pairs.
    for(var i=0; i < a.length; i++)  // Break each pair into an array.
        a[i] = a[i].split(':');

    // Now that we've parsed the cookie value, set all the names and values
    // of the state variables in this Cookie object. Note that we unescape()
    // the property value, because we called escape() when we stored it.
    for(var i = 0; i < a.length; i++) {
        this[a[i][0]] = unescape(a[i][1]);
    }

    // We're done, so return the success code.
    return true;
}

// This function is the remove() method of the Cookie object.
Cookie.prototype.remove = function() {
    var cookie;
    cookie = this.$name + '=';
    if (this.$path) cookie += '; path=' + this.$path;
    if (this.$domain) cookie += '; domain=' + this.$domain;
    cookie += '; expires=Fri, 02-Jan-1970 00:00:00 GMT';

    this.$document.cookie = cookie;
}

/**
 *
 *  REPAROBase64 encode / decode
 *  http://www.webtoolkit.info/
 *
 **/

var REPAROBase64 = {

    // private property
    _keyStr : "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=",

    // public method for encoding
    encode : function (input) {
        var output = "";
        var chr1, chr2, chr3, enc1, enc2, enc3, enc4;
        var i = 0;

        input = REPAROBase64._utf8_encode(input);

        while (i < input.length) {

            chr1 = input.charCodeAt(i++);
            chr2 = input.charCodeAt(i++);
            chr3 = input.charCodeAt(i++);

            enc1 = chr1 >> 2;
            enc2 = ((chr1 & 3) << 4) | (chr2 >> 4);
            enc3 = ((chr2 & 15) << 2) | (chr3 >> 6);
            enc4 = chr3 & 63;

            if (isNaN(chr2)) {
                enc3 = enc4 = 64;
            } else if (isNaN(chr3)) {
                enc4 = 64;
            }

            output = output +
            this._keyStr.charAt(enc1) + this._keyStr.charAt(enc2) +
            this._keyStr.charAt(enc3) + this._keyStr.charAt(enc4);

        }

        return output;
    },

    // public method for decoding
    decode : function (input) {
        var output = "";
        var chr1, chr2, chr3;
        var enc1, enc2, enc3, enc4;
        var i = 0;

        input = input.replace(/[^A-Za-z0-9\+\/\=]/g, "");

        while (i < input.length) {

            enc1 = this._keyStr.indexOf(input.charAt(i++));
            enc2 = this._keyStr.indexOf(input.charAt(i++));
            enc3 = this._keyStr.indexOf(input.charAt(i++));
            enc4 = this._keyStr.indexOf(input.charAt(i++));

            chr1 = (enc1 << 2) | (enc2 >> 4);
            chr2 = ((enc2 & 15) << 4) | (enc3 >> 2);
            chr3 = ((enc3 & 3) << 6) | enc4;

            output = output + String.fromCharCode(chr1);

            if (enc3 != 64) {
                output = output + String.fromCharCode(chr2);
            }
            if (enc4 != 64) {
                output = output + String.fromCharCode(chr3);
            }

        }

        output = REPAROBase64._utf8_decode(output);

        return output;

    },

    // private method for UTF-8 encoding
    _utf8_encode : function (string) {
        string = string.replace(/\r\n/g,"\n");
        var utftext = "";

        for (var n = 0; n < string.length; n++) {

            var c = string.charCodeAt(n);

            if (c < 128) {
                utftext += String.fromCharCode(c);
            }
            else if((c > 127) && (c < 2048)) {
                utftext += String.fromCharCode((c >> 6) | 192);
                utftext += String.fromCharCode((c & 63) | 128);
            }
            else {
                utftext += String.fromCharCode((c >> 12) | 224);
                utftext += String.fromCharCode(((c >> 6) & 63) | 128);
                utftext += String.fromCharCode((c & 63) | 128);
            }

        }

        return utftext;
    },

    // private method for UTF-8 decoding
    _utf8_decode : function (utftext) {
        var string = "";
        var i = 0;
        var c = c1 = c2 = 0;

        while ( i < utftext.length ) {

            c = utftext.charCodeAt(i);

            if (c < 128) {
                string += String.fromCharCode(c);
                i++;
            }
            else if((c > 191) && (c < 224)) {
                c2 = utftext.charCodeAt(i+1);
                string += String.fromCharCode(((c & 31) << 6) | (c2 & 63));
                i += 2;
            }
            else {
                c2 = utftext.charCodeAt(i+1);
                c3 = utftext.charCodeAt(i+2);
                string += String.fromCharCode(((c & 15) << 12) | ((c2 & 63) << 6) | (c3 & 63));
                i += 3;
            }

        }

        return string;
    }
}

var REPAROUtilities = function() {
    this.pad = function(n) {
        return n<10 ? '0'+n : n;
    }
    this.ISODateString = function(d) {
        return d.getFullYear()+'-'
            + this.pad(d.getMonth()+1)+'-'
            + this.pad(d.getDate())+' '
            + this.pad(d.getHours())+':'
            + this.pad(d.getMinutes())+':'
            + this.pad(d.getSeconds());
    }
    this.getParameter = function(href, name, dflt) {
        name = name.replace(/[\[]/,"\\\[").replace(/[\]]/,"\\\]");
        var regexS = "[\\?&]"+name+"=([^&#]*)";
        var regex = new RegExp( regexS );
        var results = regex.exec( href );
        if (!results)
            return dflt;
        else
            return unescape(results[1]).replace(/\+/g,' ');
    }

    // Function escapeHTML() takes a string as an argument and 
    // returns a new string where the following characters are replaced 
    // by their HTML entity equivalents: &, <, >, ", '. 
    this.escapeHTML = function(string) {
        if (typeof(string) != "string")
            return '';
        var newstr = string.replace(/&/g,"&amp;");
        newstr = newstr.replace(/</g,"&lt;");
        newstr = newstr.replace(/>/g,"&gt;");
        newstr = newstr.replace(/'/g,"&#039;");
        newstr = newstr.replace(/"/g,"&quot;");
        return(newstr);
    }

    this.formatArray = function(val) {
        if (val == undefined || val == null)
            return '';
        if (val.value !== undefined)
            val = val.value;
        if (typeof val == "object") {
            val = JSON.stringify(val);
        } else if (typeof val == "string")
            if (val[0] == '[' && val[val.length - 1] == "]") {
                val = val.substring(1, val.length -1);
        }
        return val;
    }

    this.showScroll = function() {
    	$(window).scroll(function(){
    	    if ($(this).scrollTop() > 100) {
    	        $('.scrollup').fadeIn();
    	    } else {
    	        $('.scrollup').fadeOut();
    	    }
    	});
    	
    	$(window).scroll(function(){
    		if ($(this).scrollTop() + $(this).height() == $(document).height()) {
    			$('.scrolldown').fadeOut();
    		} else {
    			$('.scrolldown').fadeIn();
    		}
    		
    	});
    }

    this.sumOfColumns = function(tableID, columnIndex, hasHeader) {
        var tot = 0;
        $("#" + tableID + " tr" + (hasHeader ? ":gt(0)" : ""))
            .children("td:visible:nth-child(" + columnIndex + ")")
            .each(function() {
              var val = parseInt($(this).html(), 10);
              if (isNaN(val) || val === undefined) {
                  val = 0;
              }
              tot += parseInt(val);
            });
        return tot;
    }

    this.sumOfColumnsHref = function(tableID, columnIndex, hasHeader) {
        var tot = 0;
        $("#" + tableID + " tr" + (hasHeader ? ":gt(0)" : ""))
            .children("td:visible:nth-child(" + columnIndex + ")")
            .each(function() {
              var val = parseInt($(this).text(), 10);
              if (isNaN(val) || val === undefined) {
                  val = 0;
              }
              tot += parseInt(val);
            });
        return tot;
    }
    
    this.validateIP = function(id) {
    	if (id != '' && id != null && id.match(/^\d{1,3}(?:\.\d{1,3}){3}$/)) {
    		return true;
    	}
    	return false;
    }

    this.validateFQDN = function(id) {
    	if (id != '' && id != null && id.match(/^([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\-]{0,61}[a-zA-Z0-9])(\.([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\-]{0,61}[a-zA-Z0-9]))*(\.com)$/)) {
    		return true;
    	}
    	return false;
    }

    this.validateAsset = function(id) {
    	if (id != '' && id != null && id.startsWith("ASSET") && id.length == 13) {
    		return true;
    	}
    	return false;
    }
    
    this.validateRack = function(id) {
    	if (id != '' && id != null && id.split(":").length -1 == 4) {
    		return true;
    	}
    	return false;
    }
    
    this.validateLocation = function(id) {
    	if (id != '' && id != null && (id.length == 17 || id.length == 18) && id.split("-").length == 4) {
    		return true;
    	}
    	return false;
    }
    
    this.createChart = function (divid, divdata, title, name, avg) {
	 var color = "#66CC66";
	 var text = "Pool Average";
     if (avg == null || avg == undefined) {
    	 color = "#C0C0C0";
    	 text = "";
     }
   	 $('#'+divid).highcharts({
            chart: {
                type: 'spline'
            },
            title: {
                text: title
            },
            xAxis: {
                type: 'datetime',
                tickInterval: 3600 * 1000,
            },
            yAxis: {
                title: {
                    text: name
                },
                min: 0,
                plotLines:[{
                    value:avg,
                    color: color,
                    width:2,
                    zIndex:4,
                    enabled : false,
                    label:{text:text}
                }]
            },
            plotOptions: {
           	 spline: {
           	        marker: {
           	            enabled: false
           	        }
           	    }
           },
            tooltip: {
                formatter: function() {
                        return '<b>'+ this.series.name +'</b><br/>'+
                        Highcharts.dateFormat('%a %d %b %H:%M', this.x*1000) +' '+ this.y;
                }
            },
            
            series: [{
                name: name,
                data: divdata
            }]
        });
    }

    this.trackApp = function(pageid, user) {
        // Don't track unknown users
        if (user == undefined || user == null || user == '' || user == 'null') {
            return;
        }
        _rover.setAppId(4791);
        var impEvt =_rover.createPageImpEvent(pageid);
        impEvt.setLVTrk(true);
        impEvt.getTrackData().addNvp("ui", user);
        ebayLVTr.setRover(_rover);
        ebayLVTr.setPageImpEvent(pageid);
        ebayLVTrClk._ebayLVTrackerClk_init_tracker();
        _rover.track()
    }

    this.setCookie = function(name,value,expires,path,domain,secure) {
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
    
    this.getURLParam = function (key) {
	    // Find the key and everything up to the ampersand delimiter
	    var value=RegExp(""+key+"[^&]+").exec(window.location.search);
	
	    // Return the unescaped value minus everything starting from the equals sign or an empty string
	    return unescape(!!value ? value.toString().replace(/^[^=]+./,"") : "");
    }
}
var REPAROUTIL = new REPAROUtilities();
