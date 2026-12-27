package com.ebay.cloud.reparo.auth;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;

import javax.naming.NamingException;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;

import com.ebay.iaf.IAFUtilityException;
import com.ebay.iaf.client.IAFTokenUtility;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public class EbayLdap {
  
    public static final String DOMAIN_CORP = "CORPUSER";

    private static final String MEMBER_OF = "memberOf";
    private static final String DISTINGUISHED_NAME = "distinguishedName";
    private static final String CONTEXT_FATORY = "com.sun.jndi.ldap.LdapCtxFactory";
    private static final long EXPIRATION_BUFFER =  5 * 60 * 1000;  

    // This function only found the groups in the the direct relationship, not nested group
    public static List<String> getGroups(final String user) 
        throws Exception {

        ArrayList<String> groups = new ArrayList<String>();
        DirContext context = null;
        try {
            context = new InitialDirContext(createEnvironment(
                PaasContext.getProperty("auth.ldap.dir.username"), 
                PaasContext.getProperty("auth.ldap.dir.password")));
            SearchControls controls = new SearchControls();
            controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
            String searchBase = PaasContext.getProperty("auth.ldap.dir.searchBase",  
                "OU=Accounts_User,DC=corp,DC=ebay,DC=com");
            String searchFilter = String.format(PaasContext.getProperty("auth.ldap.dir.searchFilter",  
                "(&(objectCategory=person)(objectclass=user)(samaccountname=%s))"), user);
            LOG.DEBUG(EbayLdap.class, "searchFilter: " + searchFilter);
            NamingEnumeration<SearchResult> renum = context.search(searchBase, searchFilter, controls);
            SearchResult result = null;
            String firstname;
            if (renum !=null && renum.hasMore()){
                result = renum.next();
                Attributes attrs = result.getAttributes();
                if (attrs != null){
                    Attribute namerecord = attrs.get(DISTINGUISHED_NAME);
                    if (namerecord!=null){
                        NamingEnumeration<?> all= namerecord.getAll();
                        while(all!=null&&all.hasMore()){
                            String ss = (String)all.next();
                            String[] nvp = ss.split(",");
                            if (nvp.length > 2){
                                firstname = nvp[1].trim();
                                int indexofparen = firstname.indexOf('(');
                                if (indexofparen > 0) {
                                    firstname = firstname.substring(0, indexofparen);
                                }
                            }
                            break;
                        }
                    }                   
                    Attribute attr = attrs.get(MEMBER_OF);
                    if (attr!=null){
                        NamingEnumeration<?> all= attr.getAll();
                        while(all!=null&&all.hasMore()){
                            String ss = (String)all.next();
                            if (ss != null){
                                groups.add(ss);
                            }
                        }
                    }
                }
            }
     
            LOG.DEBUG(EbayLdap.class, "Groups " + user + " are: " + StringUtils.join(groups, ","));
        } catch (Exception e) {
            LOG.WARN(EbayLdap.class, e, "Groups lookup failed: " + user);
        } finally {
            if (context != null) {
                context.close();
            }
        }
        return groups;
    }
	
    //this function returns DL members, including nested members
	public static void getDlMembersRecursive(String dl, ArrayList<String> users) throws Exception {

		ArrayList<String> subgroups = new ArrayList<String>();
		DirContext context = null;
		try {
			context = new InitialDirContext(createEnvironment(PaasContext.getProperty("auth.ldap.dir.dlmembers.username"), 
					PaasContext.getProperty("auth.ldap.dir.dlmembers.password")));
			SearchResult result = null;
			Attributes attrs = null;
			
			//get all the subgroups
			NamingEnumeration<SearchResult> renum = getAllSubGroups(dl, context);
			while (renum.hasMore()) {
				result = renum.next();
				attrs = result.getAttributes();
				if (attrs != null) {
					Attribute namerecord = attrs.get("sAMAccountName");
					subgroups.add((String) namerecord.get(0));
				}
			}

			//get all the users
			renum = getAllUsers(dl, context);
			while (renum.hasMore()) {
				result = renum.next();
				attrs = result.getAttributes();
				if (attrs != null) {
					Attribute namerecord = attrs.get("sAMAccountName");
					users.add((String) namerecord.get(0));
				}
			}

			//recursive call on each subgroup
			for (String subgroup : subgroups) {
				getDlMembersRecursive(subgroup, users);
			}
			LOG.INFO(EbayLdap.class, "DL: " + dl + " members through nested ldap search are: " + users);
			
		} catch (Exception e) {
			LOG.ERROR(EbayLdap.class, e, "Member lookup failed for DL: " + dl);
		} finally {
			if (context != null) {
				context.close();
			}
		}
	}

	private static NamingEnumeration<SearchResult> getAllSubGroups(String group, DirContext context) {

		try {
			String searchBase = "OU=Accounts_Group,DC=corp,DC=ebay,DC=com";
			SearchControls controls = new SearchControls();
			controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
			String[] attr = {"sAMAccountName"};
			controls.setReturningAttributes(attr);
			String searchFilter = String.format("(&(memberOf=cn=%s,ou=DLManager,ou=Accounts_Group,DC=corp,DC=ebay,DC=com))", group);
			NamingEnumeration<SearchResult> renum = context.search(searchBase, searchFilter, controls);
			return renum;
		} catch (Exception e) {
			LOG.ERROR(EbayLdap.class, e, "Subgroup lookup failed for: " + group);
		}

		return null;

	}

	private static NamingEnumeration<SearchResult> getAllUsers(String group, DirContext context) {

		try {
			String searchBase = "OU=Accounts_user,DC=corp,DC=ebay,DC=com";
			SearchControls controls = new SearchControls();
			controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
			String[] attr = {"sAMAccountName"};
			controls.setReturningAttributes(attr);
			String searchFilter = String.format("(&(objectCategory=user)(memberOf=cn=%s,ou=DLManager,ou=Accounts_Group,DC=corp,DC=ebay,DC=com))", group);
			NamingEnumeration<SearchResult> renum = context.search(searchBase, searchFilter, controls);
			return renum;
		} catch (Exception e) {
			LOG.ERROR(EbayLdap.class, e, "Group members lookup failed for: " + group);
		}

		return null;

	}
    
    public static String getManager(final String user) 
    throws Exception {

    DirContext context = null;
    String manager = null;
    try {
        context = new InitialDirContext(createEnvironment(
            PaasContext.getProperty("auth.ldap.dir.username"), 
            PaasContext.getProperty("auth.ldap.dir.password")));
        SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        String searchBase = PaasContext.getProperty("auth.ldap.dir.searchBase",  
            "OU=Accounts_User,DC=corp,DC=ebay,DC=com");
        String searchFilter = String.format(PaasContext.getProperty("auth.ldap.dir.searchFilter",  
            "(&(objectCategory=person)(objectclass=user)(samaccountname=%s))"), user);
        LOG.DEBUG(EbayLdap.class, "searchFilter: " + searchFilter);
        NamingEnumeration<SearchResult> renum = context.search(searchBase, searchFilter, controls);
        SearchResult result = null;
        if (renum !=null && renum.hasMore()){
            result = renum.next();
            Attributes attrs = result.getAttributes();
            String regex = "\\((.*)\\)";
            if (attrs != null){
            	Attribute managerRecord = attrs.get("manager");
            	 if (managerRecord!=null){
                     NamingEnumeration<?> all= managerRecord.getAll();
                     while(all!=null&&all.hasMore()){
                         String ss = (String)all.next();
                         Pattern pattern = Pattern.compile(regex);
                         Matcher matcher = pattern.matcher(ss);
                         while (matcher.find()) {
                        	 manager = matcher.group(1);
                           }
                         break;
                     }
                 }       
               
            }
        }
 
        LOG.DEBUG(EbayLdap.class, "Manager for " + user + " is: " + manager);
    } catch (Exception e) {
    	LOG.DEBUG(EbayLdap.class, "Manager lookup failed for " + user);
    } finally {
        if (context != null) {
            context.close();
        }
    }
    return manager;
}
    
    

    /*
     * Gets the IAF token for the end users through LDAP authentication.
     * 
     * @param domain the LDAP domain
     * @param userId
     * @param password
     * @throws SecurityServiceException
     */
    public static boolean authenticate(String user, String password) 
        throws Exception {
        // Create the initial context, if the user account or password
        // is incorrect, then this step will throw an exception
        LOG.DEBUG(EbayLdap.class, "Authenticating " + user + "...");
        DirContext ctx = new InitialDirContext(createEnvironment(user, password));
        if (ctx == null) {
            return false;
        }
        ctx.close();
        return true;
    }
      
    /*
     * Checks if a token has expired via the token header.
     * 
     * @param token the token string
     * @throws Exception
     */
    public static boolean isTokenExpired(String token) throws Exception {
        return IAFTokenUtility.isExpired(token);
    }
      
    public static long getTokenExpirationTime(String token) 
        throws Exception {
        long time = -1;
        try {
            Date dt = IAFTokenUtility.getExpirationDate(token);     
            time = dt.getTime();
        } catch (IAFUtilityException e) {
            throw new Exception("Unable to check the expiry of the token", e);
        }       
        // leave room to avoid clock sync issues
        return (time - EXPIRATION_BUFFER);  
    }

    public static Hashtable createEnvironment(final String user, final String password)
        throws Exception {
        if (StringUtils.isBlank(user) || StringUtils.isBlank(password)) {
            throw new Exception("No user or password specified.");
        }
        String principal = user;
        if (principal.indexOf("@") < 0) {
            principal += PaasContext.getProperty("ldap.domain", "@corp.ebay.com");
        }
            
        Hashtable<String,String> env = new Hashtable<String,String>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, CONTEXT_FATORY);
        env.put(Context.PROVIDER_URL, 
            PaasContext.getProperty("auth.ldap.uri", "ldaps://ldaps.corp.ebay.com:636/"));
        env.put(Context.SECURITY_AUTHENTICATION, "simple");
        env.put(Context.SECURITY_PRINCIPAL, principal);
        env.put(Context.SECURITY_CREDENTIALS, password);
        env.put("com.sun.jndi.ldap.connect.timeout", PaasContext.getProperty("auth.ldap.connect.timeout.ms", "3000"));
        env.put("com.sun.jndi.ldap.read.timeout", PaasContext.getProperty("auth.ldap.read.timeout.ms", "3000"));
        return env;
    }
}
