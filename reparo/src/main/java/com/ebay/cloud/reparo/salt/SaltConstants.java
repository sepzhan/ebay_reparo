package com.ebay.cloud.reparo.salt;

public class SaltConstants {

    public static String MINOS_ON="online";
    public static String MINOS_OFFLINE="offline";

    public static String SALT_JOB_REQUEST_BODY_TEMPLATE="[{ \"client\": \"local_async\", \"fun\": \"cmd.run\", \"eauth\": \"auto\", \"kwarg\": { \"timeout\": 28800, \"cmd\": \"{command}\"} }]";
    public static String SALT_JOB_REQUEST_BODY_CMD_PLACE_HOLDER="{command}";

    public static String DOWN_LOAD_AND_RUN_SCRIPT_RESOURCE_URL_PLACE_HOLDER="{file_url}";
    public static String FILE_NAME_PLACE_HOLDER ="{filename}";
    public static String ARGS_PLACE_HOLDER ="{args}";

    public static String REMOTE_DOWNLOAD_RESOURCE_SCRIPT_LOCAL_FOLDER_HOLDER="{local_folder}";
    public static String REMOTE_DOWNLOAD_RESOURCE_SCRIPT_FILE_PATH_HOLDER="{file_path}";

    public static String GIT_CLONE_REPO_SCRIPT_LOCAL_REPO_PLACEHOLDER = "{local_repo}";
    public static String GIT_CLONE_REPO_SCRIPT_LOCAL_FOLDER_PLACEHOLDER = "{local_folder}";
    public static String GIT_CLONE_REPO_SCRIPT_BRANCH_PLACEHOLDER = "{branch}";
    public static String GIT_CLONE_REPO_SCRIPT_GIT_REPO_PLACEHOLDER = "{git_repo_url}";

    public static String RUN_LOCAL_SCRIPT_LOCAL_EXEC_FOLDER_PLACEHOLDER = "{local_exec_folder}";

    public static String SCRUB_FILE_NAME="scrub.sh";
    public static String SCRUB_COMMAND_ARGS = "-o boot-format -s ";
    public static String RUN_NORMAL_COMMAND = "cd {local_exec_folder}; {filename} {args}";
    public static String RUN_LOCAL_SCRIPT = "cd {local_exec_folder}; ./{filename} {args}";
    public static String URL_DOWNLOAD_RESOURCE_SCRIPT = "rm -rf {file_path}; mkdir -p {local_folder}; wget {file_url} -O {file_path}; sleep 1s; chmod +xxx {file_path}";
    public static String URL_DOWNLOAD_AND_RUN_SCRIPT = "rm -rf {file_path}; mkdir -p {local_folder}; wget {file_url} -O {file_path} >/dev/null 2>&1; chmod 777 {file_path}; cd {local_folder}; sleep 1s; ./{filename} {args}";
    public static String GIT_CLONE_REPO_SCRIPT = "if test -d {local_repo}; then echo 'exist'; else mkdir -p {local_folder}; cd {local_folder}; git clone --progress -b {branch} {git_repo_url}; sleep 1s; chmod -R 777 {local_repo}; fi";


    public static String JOB_RESULT_RETURN_CODE="retcode";
    public static String JOB_RESULT_RETURN_RESULT="return";
    public static String JOB_RESULT_RETURN_SUCCESS="success";

}
