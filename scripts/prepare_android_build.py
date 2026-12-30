from pathlib import Path

def replace_once(path: Path, old: str, new: str, label: str) -> None:
    source = path.read_text()
    count = source.count(old)
    if count != 1:
        raise SystemExit(f"{label}: expected exactly one match, found {count}")
    path.write_text(source.replace(old, new, 1))

root = Path("llama.cpp/examples/llama.android/lib")
library_gradle = root / "build.gradle.kts"
replace_once(
    library_gradle,
    'abiFilters += listOf("arm64-v8a", "x86_64")',
    'abiFilters += listOf("arm64-v8a")',
    "ARM64-only native build",
)
replace_once(
    library_gradle,
    'ndkVersion = "29.0.13113456"',
    'ndkVersion = "29.0.14206865"',
    "stable Android NDK revision",
)
cmake = root / "src/main/cpp/CMakeLists.txt"
replace_once(cmake, "        set(GGML_OPENMP ON)", "        set(GGML_OPENMP OFF)", "Android NDK OpenMP setting")

engine = root / "src/main/java/com/arm/aichat/internal/InferenceEngineImpl.kt"
replace_once(
    engine,
    "    private var _readyForSystemPrompt = false\n",
    "    private var _readyForSystemPrompt = false\n"
    "    private var _nativeInitialized = false\n"
    "    private var _modelAllocated = false\n",
    "engine lifecycle flags",
)
replace_once(
    engine,
    "                init(nativeLibDir)\n"
    "                _state.value = InferenceEngine.State.Initialized\n",
    "                init(nativeLibDir)\n"
    "                _nativeInitialized = true\n"
    "                _state.value = InferenceEngine.State.Initialized\n",
    "native initialization state",
)
replace_once(
    engine,
    "            } catch (e: Exception) {\n"
    "                Log.e(TAG, \"Failed to load native library\", e)\n"
    "                throw e\n"
    "            }\n",
    "            } catch (e: LinkageError) {\n"
    "                val failure = RuntimeException(\"Failed to load native library\", e)\n"
    "                Log.e(TAG, failure.message ?: \"Native library error\", e)\n"
    "                _state.value = InferenceEngine.State.Error(failure)\n"
    "            } catch (e: Exception) {\n"
    "                Log.e(TAG, \"Failed to load native library\", e)\n"
    "                _state.value = InferenceEngine.State.Error(e)\n"
    "            }\n",
    "initialization error state",
)
replace_once(
    engine,
    "            processUserPrompt(message, predictLength).let { result ->\n"
    "                if (result != 0) {\n"
    "                    Log.e(TAG, \"Failed to process user prompt: $result\")\n"
    "                    return@flow\n"
    "                }\n"
    "            }",
    "            processUserPrompt(message, predictLength).let { result ->\n"
    "                if (result != 0) {\n"
    "                    throw RuntimeException(\"Failed to process user prompt: $result\")\n"
    "                }\n"
    "            }",
    "failed prompt state recovery",
)

replace_once(
    engine,
    "                load(pathToModel).let {\n"
    "                    // TODO-han.yin: find a better way to pass other error codes\n"
    "                    if (it != 0) throw UnsupportedArchitectureException()\n"
    "                }\n"
    "                prepare().let {",
    "                load(pathToModel).let {\n"
    "                    // TODO-han.yin: find a better way to pass other error codes\n"
    "                    if (it != 0) throw UnsupportedArchitectureException()\n"
    "                }\n"
    "                _modelAllocated = true\n"
    "                prepare().let {",
    "model allocation tracking",
)
replace_once(
    engine,
    "                    unload()\n\n"
    "                    _state.value = InferenceEngine.State.Initialized",
    "                    unload()\n"
    "                    _modelAllocated = false\n\n"
    "                    _state.value = InferenceEngine.State.Initialized",
    "normal model cleanup flag",
)
replace_once(
    engine,
    "                is InferenceEngine.State.Error -> {\n"
    "                    Log.i(TAG, \"Resetting error states...\")\n"
    "                    _state.value = InferenceEngine.State.Initialized\n"
    "                    Log.i(TAG, \"States reset!\")\n"
    "                    Unit\n"
    "                }",
    "                is InferenceEngine.State.Error -> {\n"
    "                    check(_nativeInitialized) { \"Native engine initialization failed; restart the app after fixing the native library.\" }\n"
    "                    Log.i(TAG, \"Recovering from inference error...\")\n"
    "                    if (_modelAllocated) unload()\n"
    "                    _modelAllocated = false\n"
    "                    _readyForSystemPrompt = false\n"
    "                    _state.value = InferenceEngine.State.Initialized\n"
    "                    Log.i(TAG, \"Inference state recovered.\")\n"
    "                    Unit\n"
    "                }",
    "error recovery cleanup",
)
replace_once(
    engine,
    "    override fun destroy() {\n"
    "        _cancelGeneration = true\n"
    "        runBlocking(llamaDispatcher) {\n"
    "            _readyForSystemPrompt = false\n"
    "            when(_state.value) {\n"
    "                is InferenceEngine.State.Uninitialized -> {}\n"
    "                is InferenceEngine.State.Initialized -> shutdown()\n"
    "                else -> { unload(); shutdown() }\n"
    "            }\n"
    "        }\n"
    "        llamaScope.cancel()\n"
    "    }",
    "    override fun destroy() {\n"
    "        _cancelGeneration = true\n"
    "        runBlocking(llamaDispatcher) {\n"
    "            _readyForSystemPrompt = false\n"
    "            if (_nativeInitialized) {\n"
    "                if (_modelAllocated) unload()\n"
    "                _modelAllocated = false\n"
    "                shutdown()\n"
    "                _nativeInitialized = false\n"
    "            }\n"
    "        }\n"
    "        llamaScope.cancel()\n"
    "    }",
    "safe engine destroy",
)

native = root / "src/main/cpp/ai_chat.cpp"
replace_once(
    native,
    "    g_chat_templates = common_chat_templates_init(g_model, \"\");\n"
    "    g_sampler = new_sampler(DEFAULT_SAMPLER_TEMP);\n"
    "    return 0;",
    "    g_chat_templates = common_chat_templates_init(g_model, \"\");\n"
    "    if (!g_chat_templates) return 1;\n"
    "    g_sampler = new_sampler(DEFAULT_SAMPLER_TEMP);\n"
    "    if (!g_sampler) return 2;\n"
    "    return 0;",
    "native prepare validation",
)

replace_once(
    native,
    "    if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, g_batch.get()) != 0) {\n"
    "        LOGe(\"%s: llama_decode() failed for generated token\", __func__);\n"
    "        return nullptr;\n"
    "    }",
    "    if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, g_batch.get()) != 0) {\n"
    "        LOGe(\"%s: llama_decode() failed for generated token\", __func__);\n"
    "        jclass exceptionClass = env->FindClass(\"java/lang/RuntimeException\");\n"
    "        if (exceptionClass != nullptr) {\n"
    "            env->ThrowNew(exceptionClass, \"llama_decode failed during token generation\");\n"
    "        }\n"
    "        return nullptr;\n"
    "    }",
    "generation decode error propagation",
)

replace_once(
    native,
    "    const int user_prompt_size = (int) user_tokens.size();\n"
    "    const int max_batch_size = DEFAULT_CONTEXT_SIZE - OVERFLOW_HEADROOM;\n"
    "    if (user_prompt_size > max_batch_size) {\n"
    "        const int skipped_tokens = user_prompt_size - max_batch_size;\n"
    "        user_tokens.resize(max_batch_size);\n"
    "        LOGw(\"%s: User prompt too long! Skipped %d tokens!\", __func__, skipped_tokens);\n"
    "    }\n"
    "\n"
    "    // Decode user tokens in batches\n"
    "    if (decode_tokens_in_batches(g_context, g_batch, user_tokens, current_position, true)) {\n"
    "        LOGe(\"%s: llama_decode() failed!\", __func__);\n"
    "        return 2;\n"
    "    }\n"
    "\n"
    "    // Update position\n"
    "    current_position += user_prompt_size;\n"
    "    stop_generation_position = current_position + user_prompt_size + n_predict;",
    "    int user_prompt_size = (int) user_tokens.size();\n"
    "    const int max_batch_size = DEFAULT_CONTEXT_SIZE - OVERFLOW_HEADROOM;\n"
    "    if (user_prompt_size > max_batch_size) {\n"
    "        const int skipped_tokens = user_prompt_size - max_batch_size;\n"
    "        user_tokens.resize(max_batch_size);\n"
    "        user_prompt_size = max_batch_size;\n"
    "        LOGw(\"%s: User prompt too long! Skipped %d tokens!\", __func__, skipped_tokens);\n"
    "    }\n"
    "\n"
    "    // Decode user tokens in batches\n"
    "    if (decode_tokens_in_batches(g_context, g_batch, user_tokens, current_position, true)) {\n"
    "        LOGe(\"%s: llama_decode() failed!\", __func__);\n"
    "        return 2;\n"
    "    }\n"
    "\n"
    "    // Update position\n"
    "    current_position += user_prompt_size;\n"
    "    stop_generation_position = current_position + n_predict;",
    "correct native prompt length accounting",
)

replace_once(
    native,
    "Java_com_arm_aichat_internal_InferenceEngineImpl_unload(JNIEnv * /*unused*/, jobject /*unused*/) {\n"
    "    // Reset long-term & short-term states\n"
    "    reset_long_term_states();\n"
    "    reset_short_term_states();\n\n"
    "    // Free up resources\n"
    "    common_sampler_free(g_sampler);\n"
    "    g_chat_templates.reset();\n"
    "    g_batch = common_batch();\n"
    "    llama_free(g_context);\n"
    "    llama_model_free(g_model);\n"
    "}",
    "Java_com_arm_aichat_internal_InferenceEngineImpl_unload(JNIEnv * /*unused*/, jobject /*unused*/) {\n"
    "    // Reset chat state and safely release partially initialized resources.\n"
    "    chat_msgs.clear();\n"
    "    system_prompt_position = 0;\n"
    "    current_position = 0;\n"
    "    stop_generation_position = 0;\n"
    "    reset_short_term_states();\n"
    "    if (g_context) llama_memory_clear(llama_get_memory(g_context), false);\n\n"
    "    if (g_sampler) {\n"
    "        common_sampler_free(g_sampler);\n"
    "        g_sampler = nullptr;\n"
    "    }\n"
    "    g_chat_templates.reset();\n"
    "    g_batch = common_batch();\n"
    "    if (g_context) {\n"
    "        llama_free(g_context);\n"
    "        g_context = nullptr;\n"
    "    }\n"
    "    if (g_model) {\n"
    "        llama_model_free(g_model);\n"
    "        g_model = nullptr;\n"
    "    }\n"
    "}",
    "null-safe native unload",
)
print("llama.cpp Android build/runtime patches applied.")
