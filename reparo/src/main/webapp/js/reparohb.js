// Function REPAROHandlebars() is an object that contains a variety of utility
// methods for processing JSON responses and rendering them with Handlebars
var REPAROHandlebars = function() {

    this.reparoHelpers = function() {
        Handlebars.registerHelper("debug", function(optionalValue) {
            console.log("Current Context");
            console.log("====================");
            console.log(this);
            if (optionalValue) {
                console.log("Value");
                console.log("====================");
                console.log(optionalValue);
            }
        });
        Handlebars.registerHelper('formatVal', function(name, value) {
            return REPAROUI.formatVal(name, value);
        });
        Handlebars.registerHelper('formatArray', function(name, value) {
            return REPAROUI.formatArray(name, value);
        });
        Handlebars.registerHelper('formatLabel', function(name, element) {
            return REPAROUI.getLabel(element, name);
        });
        Handlebars.registerHelper('encodeURI', function(val) {
            return encodeURIComponent(val);
        });
        Handlebars.registerHelper('formatBoolean', function(name, val, warn, tipid, tipheader, tipbody) {
            return REPAROUI.formatBoolean(name, val, warn, tipid, tipheader, tipbody);
        });
        Handlebars.registerHelper('writeSaveBox', function(id, path) {
            return writeSaveBox(id + path);
        });
        Handlebars.registerHelper('getLabel', function(properties, label) {
            return REPAROUI.getLabel(properties, label);
        });
        Handlebars.registerHelper('ifCond', function(v1, v2, options) {
            if (v1 == v2) {
                return options.fn(this);
            } else {
                return options.inverse(this);
            }
        });
        Handlebars.registerHelper('ifNot', function(v1, v2, options) {
            if (v1 != v2) {
                return options.fn(this);
            } else {
                return options.inverse(this);
            }
        });
        Handlebars.registerHelper('ifIndexOf', function(v1, v2, options) {
            if (v1 != undefined && v1.indexOf(v2) >= 0) {
                return options.fn(this);
            } else {
                return options.inverse(this);
            }
        });
        Handlebars.registerHelper('ifNotIndexOf', function(v1, v2, options) {
             if (v1 == undefined || v1.toLowerCase().indexOf(v2.toLowerCase()) < 0) {
                return options.fn(this);
            } else {
                return options.inverse(this);
            }
        });
        Handlebars.registerHelper('ifApplicableCoS', function(cos, options) {
            if (cos == 'Production' || cos == 'Infrastructure') {
                return options.fn(this);
            } else {
                return options.inverse(this);
            }
        });
        Handlebars.registerHelper('ifGreater', function(size, max, options) {
            if (size > max) {
                return options.fn(this);
            } else {
                return options.inverse(this);
            }
        });
        Handlebars.registerHelper('ifEmpty', function(val, options) {
            if (val == undefined || $.isEmptyObject(val) || val == '' || val == '[]') {
                return options.fn(this);
            } else {
                return options.inverse(this);
            }
        });
        Handlebars.registerHelper('ifNotEmpty', function(val, options) {
            if (val != undefined && !$.isEmptyObject(val) && val != '' && val != '[]') {
                return options.fn(this);
            } else {
                return options.inverse(this);
            }
        });
        Handlebars.registerHelper('eachKey', function(context, options) {
            var ret = "";
            for(var k in context) {
                ret = ret + options.fn({key:k,value:context[k]});
            }
            return ret;
        });
        Handlebars.registerHelper('eachSubkey', function(context, options) {
            var ret = "";
            for(var k in context) {
                ret = ret + options.fn({subkey:k,subvalue:context[k]});
            }
            return ret;
        });
    }
}
var REPAROHB = new REPAROHandlebars();
