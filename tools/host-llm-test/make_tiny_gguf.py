import numpy as np, gguf

rng = np.random.default_rng(0)
n_vocab, n_embd, n_head, n_ff, n_layer = 320, 64, 4, 128, 1

tokens = ["<unk>", "<s>", "</s>"] + [f"<0x{i:02X}>" for i in range(256)]
tokens += [f"\u2581w{i}" for i in range(n_vocab - len(tokens))]
types = [2, 3, 3] + [6] * 256 + [1] * (n_vocab - 259)
scores = [0.0] * n_vocab

w = gguf.GGUFWriter("testdata/tiny.gguf", "llama")
w.add_context_length(512)
w.add_embedding_length(n_embd)
w.add_block_count(n_layer)
w.add_feed_forward_length(n_ff)
w.add_head_count(n_head)
w.add_head_count_kv(n_head)
w.add_rope_dimension_count(n_embd // n_head)
w.add_layer_norm_rms_eps(1e-5)
w.add_tokenizer_model("llama")
w.add_token_list(tokens)
w.add_token_scores(scores)
w.add_token_types(types)
w.add_bos_token_id(1)
w.add_eos_token_id(2)
w.add_unk_token_id(0)

def t(shape, scale=0.05):
    return (rng.standard_normal(shape) * scale).astype(np.float32)

w.add_tensor("token_embd.weight", t((n_vocab, n_embd)))
w.add_tensor("output_norm.weight", np.ones(n_embd, dtype=np.float32))
w.add_tensor("output.weight", t((n_vocab, n_embd)))
for i in range(n_layer):
    w.add_tensor(f"blk.{i}.attn_norm.weight", np.ones(n_embd, dtype=np.float32))
    w.add_tensor(f"blk.{i}.attn_q.weight", t((n_embd, n_embd)))
    w.add_tensor(f"blk.{i}.attn_k.weight", t((n_embd, n_embd)))
    w.add_tensor(f"blk.{i}.attn_v.weight", t((n_embd, n_embd)))
    w.add_tensor(f"blk.{i}.attn_output.weight", t((n_embd, n_embd)))
    w.add_tensor(f"blk.{i}.ffn_norm.weight", np.ones(n_embd, dtype=np.float32))
    w.add_tensor(f"blk.{i}.ffn_gate.weight", t((n_ff, n_embd)))
    w.add_tensor(f"blk.{i}.ffn_up.weight", t((n_ff, n_embd)))
    w.add_tensor(f"blk.{i}.ffn_down.weight", t((n_embd, n_ff)))

w.write_header_to_file()
w.write_kv_data_to_file()
w.write_tensors_to_file()
w.close()
print("written")
