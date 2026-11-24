#!/usr/bin/env python3
"""Reproducible SMALL bilingual Russian/English mood baseline exported to ONNX, no onnx dependency.

This is a bag-of-stems linear softmax classifier trained on synthetic hand-written
sentences. It is NOT RuBERT, and no accuracy threshold is claimed. For a stronger
model, swap assets/mood.onnx + vocab.txt and the tokenizer consistently.
Requires: numpy, scikit-learn. Custom encoder emits documented ONNX protobuf.
"""
from pathlib import Path
import struct
import numpy as np
from sklearn.linear_model import LogisticRegression
ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'

POS = [
 'Сегодня замечательный день, я счастлив', 'Было весело и интересно',
 'Я рад, что все получилось', 'Чувствую спокойствие и радость', 'Прекрасная прогулка',
 'Сделал важную работу, горжусь собой', 'Очень доволен встречей',
 'Все отлично, настроение супер', 'У меня появилась надежда',
 'Благодарен за этот день', 'Много энергии и вдохновения',
 'Получил приятную новость', 'Очень люблю такие дни', 'Радуюсь успеху',
 'Сегодня я улыбаюсь', 'Прекрасно отдохнул', 'Я счастлив и благодарен',
 'Мне уютно и хорошо', 'Встретил друга и повеселел',
 'Я справился, испытываю облегчение', 'Наконец-то все удалось',
 'Меня поддержали, приятно', 'Хорошая погода улучшила настроение',
 'Я чувствую уверенность', 'Удалось выспаться и восстановиться',
 'Сияю от радости', 'Меня похвалили на работе', 'Вечер был чудесный',
 'Удача сегодня на моей стороне', 'Доволен своими достижениями',
]
NEG = [
 'Сегодня ужасный день, я расстроен', 'Мне грустно и тяжело',
 'Я очень устал, нет сил', 'Плохо себя чувствую', 'Все раздражает',
 'Испытываю тревогу и страх', 'Я злюсь из-за ссоры',
 'Обидно, что ничего не получилось', 'Чувствую одиночество',
 'Очень разочарован результатом', 'Меня беспокоят проблемы',
 'Сегодня было неприятно', 'Много стресса на работе',
 'Плакал от грусти', 'Ощущаю злость и бессилие',
 'Испугался и не смог успокоиться', 'Неудачный день',
 'Чувствую отчаяние', 'Все пошло не так', 'Уныние и усталость',
 'Потерял уверенность', 'Сегодня совершенно нет настроения',
 'Мне страшно за будущее', 'Чувствую боль и обиду',
 'Опять тревожные мысли', 'Сильно разозлился', 'Мне одиноко и холодно',
 'Очень неприятная новость', 'Я раздавлен неудачей', 'День прошел плохо',
]
NEU = [
 'Сегодня ходил в магазин', 'Утром выпил чай',
 'Работал до пяти часов', 'Прочитал две главы книги',
 'Вышел на улицу вечером', 'Сегодня среда', 'Заказал доставку еды',
 'Сделал уборку в комнате', 'Поезд приехал вовремя',
 'Приготовил себе ужин', 'Встретился с коллегой',
 'Записал планы на следующую неделю', 'Посмотрел фильм',
 'Сегодня была обычная погода', 'Проверил почту',
 'Встал в восемь утра', 'Доехал до дома', 'Запланировал встречу',
 'Закончил список дел', 'Проводил время дома',
 'Погулял полчаса', 'Сделал заметки', 'Помыл посуду',
 'Отнес документы', 'Проверил календарь',
 'Поставил будильник', 'Выпил воды', 'Прошел четыре километра',
 'Сегодня ничего особенного', 'Обычный день без событий',
]
# English examples supplement Russian training. Vocabulary is shared by the
# reproducible offline Python training script and Android's tokenizer.
POS_EN = [
 'I am happy today', 'What a wonderful and beautiful morning',
 'I feel great and excited', 'The day was fantastic', 'Had a fun evening with friends',
 'I love this moment', 'I am grateful for the support', 'Very good news',
 'I am proud of my progress', 'I enjoyed my work today',
 'I feel calm and peaceful', 'Finally I can relax', 'My friend made me smile',
 'The result was excellent', 'I got better at my job', 'Today brings me joy',
 'Success feels awesome', 'I feel a lot of hope', 'Everything turned out nice',
 'It was a lovely evening', 'I had a great workout',
 'Today was an amazing day', 'A fun and enjoyable walk',
 'I am very pleased with myself', 'The good result made me happy',
 'Things are looking bright', 'I am feeling motivated',
 'My family is doing well', 'I feel cheerful', 'We had a wonderful time',
]
NEG_EN = [
 'Today was awful', 'I feel sad and lonely', 'It was a terrible day',
 'I am unhappy with my results', 'Feeling very tired',
 'Work was stressful today', 'I am angry with myself',
 'I am worried about tomorrow', 'Very anxious today', 'I feel upset',
 'I have pain and fear', 'I hate what happened',
 'I am scared and afraid', 'That was a horrible meeting',
 'So disappointed in this result', 'I want to cry',
 'I feel sick today', 'Completely exhausted after work',
 'Everything failed again', 'I am frustrated',
 'Bad news ruined the day', 'Today I feel negative',
 'I did not enjoy the trip', 'I am not happy',
 'I cannot stop worrying', 'I feel lost', 'This was the worst day',
 'My mood is terrible', 'I am in a bad mood', 'Today has been hard',
]
NEU_EN = [
 'Today I went to the grocery store', 'I went to work',
 'Read a chapter of a book', 'Took the bus to class',
 'I had lunch at home', 'The weather was cloudy',
 'I cleaned my apartment', 'We had an office meeting',
 'I watched a movie', 'Today is Tuesday',
 'I wrote some notes', 'A train arrived at noon',
 'The calendar is full', 'I finished my tasks',
 'I drank coffee in the morning', 'I cooked dinner',
 'I walked to the shop', 'I was at home today',
 'I studied for class', 'I went to the library',
 'I bought some milk', 'The meeting took two hours',
 'I did my laundry', 'Checked my messages',
 'I went outside for a walk', 'This is an ordinary day',
 'I took some photos', 'I woke up at seven',
 'I watched a lecture', 'I read some news',
]
# Stem vocabulary enables recognition of inflections, but not complex negation.
POS_STEMS = 'счаст радост весел прекрас отлич супер хорош довол благодар вдохнов прият любл улыб горж успе удач поддерж уют надежд увер спокой чудес облегчен получи восстановилось получилось смог справил похвал интерес'.split()
NEG_STEMS = 'ужас расстро груст тяжело устал плохо раздраж тревог страх злост злюсь обид одиноч разочар проблем неприят стресс плак бессил испуга неудач отчаян уныни потерял страшн боль холод раздавлен тревож разозли не смог не получилось'.split()
NEU_STEMS = 'магазин чай работ книг улиц сред заказ уборк поезд приготов ужин коллег план погод почт утр дом календар будильник вод километр обычн встреч документ фильм'.split()
POS_EN_STEMS = 'happy great wonder beaut fantastic fun love grateful good proud enjoy calm peaceful relax smile excellent better joy success awesome hope nice lovely amazing pleased bright cheerful motivated well'.split()
NEG_EN_STEMS = 'awful sad lonely terrible unhappy tired stress angry worri anxious upset pain fear hate scared afraid horrible disappoint cry sick exhaust fail frustrat bad negative lost worst hard'.split()
NEU_EN_STEMS = 'today grocery store work read chapter book bus class lunch home weather cloud clean apartment office meet watch movie tuesday write note train calendar task coffee morn cook dinner walk shop studi library milk hour laundr check message outside ordin photo woke lecture news'.split()
VOCAB = list(dict.fromkeys(POS_STEMS + NEG_STEMS + NEU_STEMS + POS_EN_STEMS + NEG_EN_STEMS + NEU_EN_STEMS))
# Negation is signaled by a separate indicator, still a simple baseline.
VOCAB += ['__negation__']

def vectorize(text):
    import re
    words = re.findall(r'[a-zа-яё]+', text.lower())
    vec = [float(any(stem in w for w in words)) for stem in VOCAB[:-1]]
    vec.append(float('не' in words or 'нет' in words))
    return vec

texts = POS + NEG + NEU + POS_EN + NEG_EN + NEU_EN
labels = [2]*len(POS) + [0]*len(NEG) + [1]*len(NEU) + [2]*len(POS_EN) + [0]*len(NEG_EN) + [1]*len(NEU_EN)
X = np.asarray([vectorize(t) for t in texts], dtype=np.float32)
model = LogisticRegression(max_iter=1500, C=2.0, random_state=42)
model.fit(X, labels)
# class order [0 negative, 1 neutral, 2 positive], ONNX output follows same.
assert list(model.classes_) == [0,1,2]
W = model.coef_.T.astype('<f4').tobytes(order='C')
B = model.intercept_.astype('<f4').tobytes()

# Tiny standalone protobuf writer for ONNX IR7 / opset13 / float32 MatMul+Add.
def varint(n):
    out = bytearray()
    while n >= 128:
        out.append((n & 127) | 128); n >>= 7
    out.append(n)
    return bytes(out)  # Append the final byte exactly once (old v1.3 ONNX was malformed)
def field(n, kind, value):
    if kind == 0: return varint(n*8) + varint(value)
    if isinstance(value, str): value = value.encode()
    return varint(n*8 + 2) + varint(len(value)) + value

def pack(*parts): return b''.join(parts)
def dim(value): return field(1, 0, value)
def shape(dims): return pack(*(field(1,2,dim(d)) for d in dims))
def typ(dims): return field(1,2,pack(field(1,0,1), field(2,2,shape(dims))))
def info(name, dims): return pack(field(1,2,name),field(2,2,typ(dims)))
def tensor(name, dims, raw):
    return pack(*(field(1,0,d) for d in dims), field(2,0,1), field(8,2,name), field(9,2,raw))
def node(op, input_names, output):
    return pack(*(field(1,2,v) for v in input_names), field(2,2,output), field(4,2,op))
F = len(VOCAB)
graph = pack(
    field(1,2,node('MatMul',['features','W'],'multiplied')),
    field(1,2,node('Add',['multiplied','B'],'logits')),
    field(2,2,'mood_linear_v1'),
    field(5,2,tensor('W',[F,3],W)),
    field(5,2,tensor('B',[3],B)),
    field(11,2,info('features',[1,F])),
    field(12,2,info('logits',[1,3])),
)
model_bytes = pack(field(1,0,7), field(2,2,'MoodAtlas'),field(3,2,'1'), field(7,2,graph),
                   field(8,2,field(2,0,13)))
ASSETS.mkdir(parents=True,exist_ok=True)
(ASSETS/'mood.onnx').write_bytes(model_bytes)
(ASSETS/'vocab.txt').write_text('\n'.join(VOCAB)+'\n',encoding='utf-8')
print('ONNX generated',len(model_bytes),'bytes', 'features',F,'train samples',len(texts))
for phrase in ['Я рад и счастлив','Сегодня все плохо, я устал','Сегодня ходил в магазин','I feel happy and great','I feel awful and sad','I went to the store']:
    scores=np.dot(np.asarray(vectorize(phrase)),model.coef_.T)+model.intercept_
    print(repr(phrase), ['негативная','нейтральная','позитивная'][int(scores.argmax())])
