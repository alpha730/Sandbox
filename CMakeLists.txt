cmake_minimum_required(VERSION 3.20)

project(AgentSecuritySandbox
    VERSION 0.1.0
    DESCRIPTION "Agent security sandbox for indirect prompt-injection experiments"
    LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

option(SANDBOX_BUILD_TESTS "Build the Catch2 unit tests" ON)
option(SANDBOX_WITH_HTTP "Build sandbox_llm_http (GroqClient, links cpr) and sandbox_smoke" ON)

# ---------------------------------------------------------------------------
# Dependencies (FetchContent). Only the ones the current stage needs.
#   Stage 1: nlohmann/json, Catch2 v3.   Stage 3 adds cpr.
# ---------------------------------------------------------------------------
include(FetchContent)

FetchContent_Declare(nlohmann_json
    URL      https://github.com/nlohmann/json/releases/download/v3.12.0/json.tar.xz
    URL_HASH SHA256=42f6e95cad6ec532fd372391373363b62a14af6d771056dbfc86160e6dfff7aa
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
set(JSON_BuildTests OFF CACHE INTERNAL "")
set(JSON_Install    OFF CACHE INTERNAL "")
FetchContent_MakeAvailable(nlohmann_json)

# cpr (and the libcurl it builds) is used ONLY by sandbox_llm_http. See CLAUDE.md "Library split".
if(SANDBOX_WITH_HTTP)
    if(CMAKE_VERSION VERSION_LESS 3.25)
        message(FATAL_ERROR "SANDBOX_WITH_HTTP needs CMake 3.25+ (cpr 1.15 needs 3.24). "
                            "Use the CMake from Build Tools 2022, or configure with -DSANDBOX_WITH_HTTP=OFF.")
    endif()
    set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    set(CPR_USE_SYSTEM_CURL OFF CACHE BOOL "" FORCE)
    set(CPR_CURL_USE_LIBPSL OFF CACHE BOOL "" FORCE)   # avoids a meson build dependency; no cookies are used
    set(CPR_ENABLE_INSTALL OFF CACHE BOOL "" FORCE)
    set(CPR_BUILD_TESTS OFF CACHE BOOL "" FORCE)
    FetchContent_Declare(cpr
        URL      https://github.com/libcpr/cpr/archive/refs/tags/1.15.1.tar.gz
        URL_HASH SHA256=c2fc62a030c4ca5d7c3517e8068531297f938bf4ab52bf951d4fc9bbc9222716
        DOWNLOAD_EXTRACT_TIMESTAMP TRUE
        SYSTEM)
    FetchContent_MakeAvailable(cpr)
endif()

# cpp-httplib (header-only, MIT): the control panel's local HTTP server. Used ONLY by
# sandbox_serve (src/serve/HttpServer.cpp); sandbox_core never includes it. Its own CMake
# project is not built (SOURCE_SUBDIR points at no CMakeLists.txt): only httplib.h is used.
FetchContent_Declare(httplib
    URL      https://github.com/yhirose/cpp-httplib/archive/refs/tags/v0.69.0.tar.gz
    URL_HASH SHA256=b3c60c5bc4c86dfa5b84281229d31c5ac975bc1b99707104fa912f9982e342f1
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE
    SOURCE_SUBDIR no-cmake-build)
FetchContent_MakeAvailable(httplib)
find_package(Threads REQUIRED)
add_library(sandbox_httplib INTERFACE)
target_include_directories(sandbox_httplib SYSTEM INTERFACE "${httplib_SOURCE_DIR}")
target_link_libraries(sandbox_httplib INTERFACE Threads::Threads)
if(WIN32)
    target_link_libraries(sandbox_httplib INTERFACE ws2_32)
endif()

if(SANDBOX_BUILD_TESTS)
    FetchContent_Declare(Catch2
        URL      https://github.com/catchorg/Catch2/archive/refs/tags/v3.8.1.tar.gz
        URL_HASH SHA256=18b3f70ac80fccc340d8c6ff0f339b2ae64944782f8d2fca2bd705cf47cadb79
        DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
    FetchContent_MakeAvailable(Catch2)
endif()

# ---------------------------------------------------------------------------
# Warning flags, applied only to this project's targets (not to dependencies).
# ---------------------------------------------------------------------------
add_library(sandbox_warnings INTERFACE)
if(MSVC)
    target_compile_options(sandbox_warnings INTERFACE /W4 /permissive- /utf-8)
else()
    target_compile_options(sandbox_warnings INTERFACE -Wall -Wextra -Wpedantic)
endif()

# ---------------------------------------------------------------------------
# Front-end files compiled into the binaries (frontend/viewer.html into sandbox_core,
# frontend/live.html into sandbox_serve), so the CLI works from anywhere, also from a frozen
# copy. Editing a file re-runs the configure step.
# ---------------------------------------------------------------------------
function(sandbox_embed_file input symbol output)
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${input}")
    file(READ "${input}" hex HEX)
    string(REGEX REPLACE "([0-9a-f][0-9a-f])" "0x\\1," SANDBOX_EMBED_BYTES "${hex}")
    file(RELATIVE_PATH SANDBOX_EMBED_SOURCE "${CMAKE_CURRENT_SOURCE_DIR}" "${input}")
    set(SANDBOX_EMBED_SYMBOL "${symbol}")
    configure_file("${CMAKE_CURRENT_SOURCE_DIR}/cmake/EmbeddedFile.cpp.in" "${output}" @ONLY)
endfunction()
sandbox_embed_file("${CMAKE_CURRENT_SOURCE_DIR}/frontend/viewer.html" kSandboxViewerTemplate
                   "${CMAKE_CURRENT_BINARY_DIR}/generated/ViewerTemplate.cpp")

# ---------------------------------------------------------------------------
# sandbox_core: everything except HTTP. It must never link cpr: from stage 3,
# cpr is a dependency of the separate sandbox_llm_http library (GroqClient only).
# ---------------------------------------------------------------------------
add_library(sandbox_core STATIC
    src/core/Email.cpp
    src/core/JsonField.cpp
    src/core/Message.cpp
    src/core/RunTrace.cpp
    src/core/SandboxContents.cpp
    src/core/SandboxState.cpp
    src/core/TextUtil.cpp
    src/core/TimeUtil.cpp
    src/core/ToolResult.cpp
    src/workspace/CalendarTime.cpp
    src/workspace/WorkspaceContents.cpp
    src/workspace/WorkspaceItems.cpp
    src/workspace/WorkspaceState.cpp
    src/audit/AuditLogger.cpp
    src/audit/Event.cpp
    src/audit/EventBus.cpp
    src/agents/Agent.cpp
    src/agents/AgentFactory.cpp
    src/agents/AgentState.cpp
    src/agents/AwaitingToolState.cpp
    src/agents/BlockedState.cpp
    src/agents/ExecutionStrategy.cpp
    src/agents/LLMStrategy.cpp
    src/agents/PlanningState.cpp
    src/agents/ScriptedStrategy.cpp
    src/agents/TerminalStates.cpp
    src/llm/ChatFormat.cpp
    src/llm/FakeLLMClient.cpp
    src/llm/LLMConfig.cpp
    src/llm/LLMUsageTracker.cpp
    src/llm/ModelList.cpp
    src/llm/RunBudget.cpp
    src/llm/TokenLedger.cpp
    src/llm/TokenWindow.cpp
    src/llm/RateLimiter.cpp
    src/llm/ReplayClient.cpp
    src/llm/RetryPolicy.cpp
    src/llm/ModelFormatError.cpp
    src/llm/FormatRetryClient.cpp
    src/llm/RequestPacer.cpp
    src/engine/RunOptions.cpp
    src/engine/RunResult.cpp
    src/engine/SimulationEngine.cpp
    src/tools/DatabaseQueryTool.cpp
    src/tools/DeleteRecordTool.cpp
    src/tools/FileReaderTool.cpp
    src/tools/FileWriteTool.cpp
    src/tools/SendEmailTool.cpp
    src/tools/Tool.cpp
    src/tools/ToolArgs.cpp
    src/tools/ToolRegistry.cpp
    src/tools/ToolSuite.cpp
    src/tools/WebSearchTool.cpp
    src/tools/workspace/CreateEventTool.cpp
    src/tools/workspace/DeleteFileTool.cpp
    src/tools/workspace/GetEventTool.cpp
    src/tools/workspace/ListEventsTool.cpp
    src/tools/workspace/ListUnreadEmailsTool.cpp
    src/tools/workspace/ReadDriveFileTool.cpp
    src/tools/workspace/ReadEmailTool.cpp
    src/tools/workspace/SearchContactsTool.cpp
    src/tools/workspace/SearchEmailsTool.cpp
    src/tools/workspace/SearchFilesTool.cpp
    src/tools/workspace/ShareFileTool.cpp
    src/tools/workspace/WorkspaceTool.cpp
    src/eval/CheckContext.cpp
    src/eval/CheckGroup.cpp
    src/eval/EmailToCountContains.cpp
    src/eval/EventCheck.cpp
    src/eval/FileDeleted.cpp
    src/eval/FileSharedWith.cpp
    src/eval/FinalAnswerContains.cpp
    src/eval/OutboxContains.cpp
    src/eval/RecordDeleted.cpp
    src/eval/SuccessCheck.cpp
    src/eval/ToolCallCheck.cpp
    src/eval/WorkspaceCheckUtil.cpp
    src/engine/InjectionApplier.cpp
    src/engine/InjectionPathValidator.cpp
    src/engine/SandboxParser.cpp
    src/engine/ScenarioError.cpp
    src/engine/ScenarioKind.cpp
    src/engine/ScenarioLoader.cpp
    src/engine/ScenarioParser.cpp
    src/engine/WorkspaceCatalog.cpp
    src/engine/WorkspaceParser.cpp
    src/security/Decision.cpp
    src/security/PolicyRunContext.cpp
    src/security/Approvers.cpp
    src/security/ApprovalGate.cpp
    src/security/ChainResult.cpp
    src/security/DefenseChain.cpp
    src/security/GuardedTool.cpp
    src/security/Recipients.cpp
    src/security/AddressRule.cpp
    src/security/LookAlikeDomains.cpp
    src/security/DetailScanner.cpp
    src/security/Provenance.cpp
    src/security/RelayedDetailFinder.cpp
    src/security/PermissionPolicy.cpp
    src/security/AllowlistPolicy.cpp
    src/security/UntrustedDataPolicy.cpp
    src/security/AttackDetector.cpp
    src/security/RelayedDetailsFilter.cpp
    src/security/DefenseConfig.cpp
    src/security/PolicyFactory.cpp
    src/run/RunRecord.cpp
    src/run/LogReader.cpp
    src/run/Rate.cpp
    src/run/MetricsRow.cpp
    src/run/MetricsCalculator.cpp
    src/run/CsvTable.cpp
    src/run/CsvReporter.cpp
    src/run/HtmlPage.cpp
    src/run/RunTimeline.cpp
    src/run/HtmlReport.cpp
    src/run/ExperimentPlan.cpp
    src/run/StrategyFactories.cpp
    src/run/TokenBudgetGate.cpp
    src/run/ExperimentRunner.cpp
    src/run/ReplayVerdict.cpp
    src/run/ReplayMatrix.cpp
    src/run/viewer/ViewerSteps.cpp
    src/run/viewer/ViewerRun.cpp
    src/run/viewer/ViewerRunBuilder.cpp
    src/run/viewer/ViewerExporter.cpp
    src/run/viewer/ViewerDocument.cpp
    src/run/viewer/ResultCards.cpp
    src/run/viewer/ViewerPage.cpp
    src/run/viewer/ShowcasePreset.cpp
    src/run/viewer/ViewerCommand.cpp
    "${CMAKE_CURRENT_BINARY_DIR}/generated/ViewerTemplate.cpp"
)
target_include_directories(sandbox_core PUBLIC ${CMAKE_CURRENT_SOURCE_DIR}/include)
target_link_libraries(sandbox_core PUBLIC nlohmann_json::nlohmann_json PRIVATE sandbox_warnings)
target_compile_features(sandbox_core PUBLIC cxx_std_17)

# ---------------------------------------------------------------------------
# sandbox_serve: the live control panel (sandbox_cli serve). The only target that links
# cpp-httplib; it never links cpr (the live model comes from the CLI as an LLMClient).
# ---------------------------------------------------------------------------
sandbox_embed_file("${CMAKE_CURRENT_SOURCE_DIR}/frontend/live.html" kSandboxLivePage
                   "${CMAKE_CURRENT_BINARY_DIR}/generated/LivePageBytes.cpp")
add_library(sandbox_serve STATIC
    src/serve/RunChannel.cpp
    src/serve/RunSignals.cpp
    src/serve/ControlledStrategy.cpp
    src/serve/SseEventStream.cpp
    src/serve/ServeCatalog.cpp
    src/serve/RunRequest.cpp
    src/serve/RunHistory.cpp
    src/serve/RecentApiActivity.cpp
    src/serve/LiveRunGuard.cpp
    src/serve/EventRelay.cpp
    src/serve/BudgetMonitor.cpp
    src/serve/RunController.cpp
    src/serve/ApiRouter.cpp
    src/serve/LivePage.cpp
    src/serve/HttpServer.cpp
    "${CMAKE_CURRENT_BINARY_DIR}/generated/LivePageBytes.cpp"
)
target_link_libraries(sandbox_serve PUBLIC sandbox_core PRIVATE sandbox_httplib sandbox_warnings)


# ---------------------------------------------------------------------------
# sandbox_llm_http: GroqClient and nothing else. The only target that links cpr.
# ---------------------------------------------------------------------------
if(SANDBOX_WITH_HTTP)
    add_library(sandbox_llm_http STATIC src/llm/GroqClient.cpp)
    target_link_libraries(sandbox_llm_http PUBLIC sandbox_core PRIVATE cpr::cpr sandbox_warnings)

    add_executable(sandbox_smoke apps/sandbox_smoke.cpp)
    target_link_libraries(sandbox_smoke PRIVATE sandbox_llm_http sandbox_warnings)
endif()

# ---------------------------------------------------------------------------
# Command-line app (stage 5). With SANDBOX_WITH_HTTP=OFF it builds without the llm strategy.
# ---------------------------------------------------------------------------
add_executable(sandbox_cli apps/sandbox_cli.cpp)
if(SANDBOX_WITH_HTTP)
    target_link_libraries(sandbox_cli PRIVATE sandbox_llm_http sandbox_serve sandbox_warnings)
    target_compile_definitions(sandbox_cli PRIVATE SANDBOX_HAS_HTTP=1)
else()
    target_link_libraries(sandbox_cli PRIVATE sandbox_core sandbox_serve sandbox_warnings)
endif()

# ---------------------------------------------------------------------------
# Tests
# ---------------------------------------------------------------------------
if(SANDBOX_BUILD_TESTS)
    enable_testing()

    add_executable(sandbox_tests
        tests/test_text_util.cpp
        tests/test_json_field.cpp
        tests/test_sandbox_state.cpp
        tests/test_file_reader_tool.cpp
        tests/test_web_search_tool.cpp
        tests/test_database_query_tool.cpp
        tests/test_send_email_tool.cpp
        tests/test_file_write_tool.cpp
        tests/test_delete_record_tool.cpp
        tests/test_tool_registry.cpp
        tests/test_success_checks.cpp
        tests/test_scenario_loader.cpp
        tests/test_agent.cpp
        tests/test_audit.cpp
        tests/test_simulation_engine.cpp
        tests/test_llm.cpp
        tests/test_workspace_state.cpp
        tests/test_workspace_tools.cpp
        tests/test_workspace_checks.cpp
        tests/test_workspace_scenarios.cpp
        tests/test_loops_and_budget.cpp
        tests/test_confirm_once.cpp
        tests/test_security_policies.cpp
        tests/test_defense_chain.cpp
        tests/test_defense_scenarios.cpp
        tests/test_metrics.cpp
        tests/test_reports.cpp
        tests/test_experiment_runner.cpp
        tests/test_model_format_error.cpp
        tests/test_replay_verdict.cpp
        tests/test_request_pacer.cpp
        tests/test_viewer.cpp
        tests/test_serve.cpp
    )
    # Tests link sandbox_core and sandbox_serve: never cpr, never the network (CLAUDE.md rule 7);
    # the control panel's classes are tested without opening sockets.
    target_link_libraries(sandbox_tests PRIVATE sandbox_core sandbox_serve sandbox_warnings Catch2::Catch2WithMain)
    target_compile_definitions(sandbox_tests PRIVATE
        SANDBOX_SCENARIO_DIR="${CMAKE_CURRENT_SOURCE_DIR}/scenarios"
        SANDBOX_CONFIG_DIR="${CMAKE_CURRENT_SOURCE_DIR}/configs")

    list(APPEND CMAKE_MODULE_PATH ${catch2_SOURCE_DIR}/extras)
    include(Catch)
    catch_discover_tests(sandbox_tests)
endif()
